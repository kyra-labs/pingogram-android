package dev.kyralabs.pingogram.core.notifications

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Downloads an update of Pingogram in the background (`docs/adr/0056-in-app-updater.md`), in WorkManager's foreground
 * service of type `dataSync` like a chat export ([ChatExportWorker]), with its progress as the notification
 * ([AppUpdateNotificationBuilder]) and as the work's own ([WorkManagerAppUpdateDownloads]).
 *
 * Not a `@HiltWorker`: Hilt's list of workers would keep it, and the updater with it, in the Play build, where nothing
 * starts it.
 */
class AppUpdateWorker internal constructor(
    context: Context,
    parameters: WorkerParameters,
    private val dependencies: Dependencies,
    private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : CoroutineWorker(context, parameters) {
    /** For WorkManager, which makes a worker by its class. */
    constructor(context: Context, parameters: WorkerParameters) : this(
        context,
        parameters,
        EntryPointAccessors.fromApplication<Dependencies>(context),
    )

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun appUpdateRepository(): AppUpdateRepository

        fun appUpdateDownloader(): AppUpdateDownloader
    }

    private val notifications = AppUpdateNotificationBuilder(context)

    /** Android 12+ may refuse the foreground when the download goes on by itself, in the background. */
    private var isInForeground = false

    override suspend fun doWork(): Result {
        // How an earlier download ended doesn't stay beside this one.
        notifications.clearFinished()
        val update = update() ?: return Result.failure()
        enterForeground()
        val result = dependencies.appUpdateDownloader().download(update) { bytes -> showProgress(update, bytes) }
        return when (result) {
            AppUpdateDownloadResult.Ready -> {
                notifications.finished(update.versionName, isReady = true)
                Result.success()
            }

            // It waits for a connection and goes on ([WorkManagerAppUpdateDownloads.start]'s constraint).
            AppUpdateDownloadResult.Offline -> {
                Result.retry()
            }

            else -> {
                notifications.finished(update.versionName, isReady = false)
                Result.failure(workDataOf(REASON to result.name))
            }
        }
    }

    /** The version it was started for; null when a check has found another one since. */
    private suspend fun update(): AppUpdate? =
        dependencies
            .appUpdateRepository()
            .status
            .first()
            .update
            ?.takeIf { it.versionCode == inputData.getLong(VERSION_CODE, 0) }

    private var shown = time.markNow() - UPDATE_INTERVAL

    private suspend fun showProgress(
        update: AppUpdate,
        bytes: Long,
    ) {
        if (shown.elapsedNow() < UPDATE_INTERVAL && bytes < update.file.size) return
        shown = time.markNow()
        setProgress(workDataOf(BYTES to bytes))
        if (isInForeground) notifications.update(running(bytes))
    }

    private suspend fun enterForeground() {
        try {
            setForeground(getForegroundInfo())
            isInForeground = true
        } catch (refused: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: it runs on while Android keeps the process.
            Log.w(TAG, "Update not in the foreground: ${refused.javaClass.simpleName}")
        }
    }

    /** Before Android 12, expedited work runs in WorkManager's foreground service from the start. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val id = AppUpdateNotificationBuilder.NOTIFICATION_ID
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, running(bytes = null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, running(bytes = null))
        }
    }

    private fun running(bytes: Long?) =
        notifications.running(
            versionName = inputData.getString(VERSION_NAME).orEmpty(),
            bytes = bytes,
            size = inputData.getLong(SIZE, 0),
            cancel = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
        )

    internal companion object {
        /** How often the notification and the page see the progress anew. */
        val UPDATE_INTERVAL = 1.seconds

        /** The work's input: the version it was started for. */
        const val VERSION_CODE = "version_code"
        const val VERSION_NAME = "version_name"
        const val SIZE = "size"

        /** The work's progress: how many bytes are on the phone. */
        const val BYTES = "bytes"

        /** The failed work's output: the name of an [AppUpdateDownloadResult]. */
        const val REASON = "reason"

        private const val TAG = "AppUpdate"
    }
}
