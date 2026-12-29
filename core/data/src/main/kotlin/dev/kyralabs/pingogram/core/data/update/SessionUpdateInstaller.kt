package dev.kyralabs.pingogram.core.data.update

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateInstall
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/**
 * [AppUpdateInstaller] on Android's `PackageInstaller`. Android answers through [statusIntent], an explicit broadcast
 * whose receiver calls [onStatus]. The package source stays unset: saying "from a store" would be untrue, and "from a
 * file" makes Android 13 restrict what the app may do afterwards.
 *
 * @param scope outlives the page, on `io`: leaving the page while the file is copied must not break it.
 * @param openFile opens an APK in Android's own installer; false when nothing can.
 */
internal class SessionUpdateInstaller(
    private val context: Context,
    private val files: UpdateFiles,
    private val statusIntent: Intent,
    private val scope: CoroutineScope,
    override val isInCall: Flow<Boolean>,
    private val openFile: (File) -> Boolean,
) : AppUpdateInstaller {
    private val sessions: PackageInstaller get() = context.packageManager.packageInstaller
    private val mutableState = MutableStateFlow(AppUpdateInstall.Idle)

    /** The session whose answers count; those of an abandoned one still arrive. */
    @Volatile
    private var current: Int? = null

    /** Android has shown its question for [current], so a refusal is the user's. */
    @Volatile
    private var hasAsked = false

    override val state: StateFlow<AppUpdateInstall> = mutableState.asStateFlow()

    override fun isAllowed(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun install(update: AppUpdate) {
        if (mutableState.getAndUpdate { AppUpdateInstall.Installing } == AppUpdateInstall.Installing) return
        scope.launch {
            try {
                commit(files.checked(update))
            } catch (error: IOException) {
                fail(error)
            } catch (error: IllegalStateException) {
                fail(error)
            } catch (error: SecurityException) {
                fail(error)
            }
        }
    }

    override fun openInstaller(update: AppUpdate): Boolean = openFile(files.checked(update))

    /** Android's answer, on [statusIntent]'s broadcast. */
    fun onStatus(answer: Intent) {
        if (answer.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, NO_SESSION) != current) return
        when (val status = answer.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                ask(answer)
            }

            PackageInstaller.STATUS_SUCCESS -> {
                mutableState.value = AppUpdateInstall.Idle
            }

            else -> {
                Log.w(TAG, "Not installed: $status ${answer.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                val isDeclined = status == PackageInstaller.STATUS_FAILURE_ABORTED && hasAsked
                mutableState.value = if (isDeclined) AppUpdateInstall.Idle else AppUpdateInstall.Failed
            }
        }
    }

    /** Shows Android's question. The page is back at "Install" behind it, for a user who leaves it unanswered. */
    private fun ask(answer: Intent) {
        val question = IntentCompat.getParcelableExtra(answer, Intent.EXTRA_INTENT, Intent::class.java)
        if (question == null) {
            mutableState.value = AppUpdateInstall.Failed
            return
        }
        hasAsked = true
        mutableState.value =
            try {
                context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                AppUpdateInstall.Idle
            } catch (_: ActivityNotFoundException) {
                AppUpdateInstall.Failed
            }
    }

    private suspend fun commit(apk: File) {
        // Left over from a question nobody answered; each holds a copy of the file.
        sessions.mySessions.forEach { sessions.abandonSession(it.sessionId) }
        val id = sessions.createSession(parameters(apk.length()))
        current = id
        hasAsked = false
        sessions.openSession(id).use { session ->
            session.openWrite(apk.name, 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            if (isInCall.first()) {
                // It came while the file was copied, and the installation would end it.
                session.abandon()
                mutableState.value = AppUpdateInstall.Idle
            } else {
                session.commit(answerTo(id).intentSender)
            }
        }
    }

    private fun parameters(size: Long) =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(size)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android still asks when it wants to, such as for the first update.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }

    /** Android fills its answer into the intent, so it has to be mutable; it is explicit, so nobody else gets it. */
    private fun answerTo(session: Int): PendingIntent {
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            context,
            session,
            statusIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
    }

    private fun fail(error: Exception) {
        Log.w(TAG, "Not installed: ${error.javaClass.simpleName}")
        mutableState.value = AppUpdateInstall.Failed
    }

    private companion object {
        const val TAG = "AppUpdate"

        const val NO_SESSION = -1
    }
}
