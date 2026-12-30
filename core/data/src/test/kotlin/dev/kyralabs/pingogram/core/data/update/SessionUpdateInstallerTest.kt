package dev.kyralabs.pingogram.core.data.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import dev.kyralabs.pingogram.core.domain.model.AppUpdateInstall
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** What is handed to Android's `PackageInstaller`, and what each of its answers means for the page. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class SessionUpdateInstallerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val sessions = context.packageManager.packageInstaller
    private val update = appUpdate(ByteArray(100_000) { it.toByte() })
    private val files by lazy { UpdateFiles(folder.root) }
    private val scope = TestScope(StandardTestDispatcher())
    private val isInCall = MutableStateFlow(false)
    private val opened = mutableListOf<File>()
    private val installer by lazy {
        SessionUpdateInstaller(context, files, Intent("status").setPackage(context.packageName), scope, isInCall) {
            opened += it
            true
        }
    }

    @Before
    fun setUp() {
        files.checked(update).writeBytes(ByteArray(100_000) { it.toByte() })
    }

    private fun install(): Int {
        installer.install(update)
        assertEquals(AppUpdateInstall.Installing, installer.state.value)
        scope.runCurrent()
        return sessions.mySessions.maxOf { it.sessionId }
    }

    private fun answer(
        session: Int,
        status: Int,
        question: Intent? = null,
    ) = installer.onStatus(
        Intent()
            .putExtra(PackageInstaller.EXTRA_SESSION_ID, session)
            .putExtra(PackageInstaller.EXTRA_STATUS, status)
            .putExtra(Intent.EXTRA_INTENT, question),
    )

    @Test
    fun `hands the checked file to a session for this app`() {
        val id = install()

        val session = checkNotNull(sessions.getSessionInfo(id))
        assertEquals(context.packageName, session.appPackageName)
        assertEquals(AppUpdateInstall.Installing, installer.state.value)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `shows Android's question, and a user who declines is back at Install without an error`() {
        val id = install()

        answer(id, PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("question"))

        val shown = shadowOf(context).nextStartedActivity
        assertEquals("question", shown.action)
        assertTrue(shown.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(AppUpdateInstall.Idle, installer.state.value)
        answer(id, PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(AppUpdateInstall.Idle, installer.state.value)
    }

    @Test
    fun `any other failure is one, also a refusal nobody was asked about`() {
        val failures =
            listOf(
                PackageInstaller.STATUS_FAILURE,
                PackageInstaller.STATUS_FAILURE_ABORTED,
                PackageInstaller.STATUS_FAILURE_BLOCKED,
                PackageInstaller.STATUS_FAILURE_CONFLICT,
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
                PackageInstaller.STATUS_FAILURE_INVALID,
                PackageInstaller.STATUS_FAILURE_STORAGE,
            )

        failures.forEach { status ->
            answer(install(), status)
            assertEquals("$status", AppUpdateInstall.Failed, installer.state.value)
        }
        answer(install(), PackageInstaller.STATUS_PENDING_USER_ACTION, question = null)
        assertEquals(AppUpdateInstall.Failed, installer.state.value)
        assertNull(shadowOf(context).nextStartedActivity)
        // The user agreed, and then it failed.
        val asked = install()
        answer(asked, PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("question"))
        answer(asked, PackageInstaller.STATUS_FAILURE_INVALID)
        assertEquals(AppUpdateInstall.Failed, installer.state.value)
    }

    @Test
    fun `an answer for an older session changes nothing, and only the newest one is left`() {
        val older = install()
        answer(older, PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("question"))
        val newer = install()

        answer(older, PackageInstaller.STATUS_FAILURE_ABORTED)

        assertEquals(AppUpdateInstall.Installing, installer.state.value)
        assertEquals(listOf(newer), sessions.mySessions.map { it.sessionId })
    }

    @Test
    fun `a call that comes while the file is copied is not ended`() {
        isInCall.value = true

        installer.install(update)
        scope.runCurrent()

        assertEquals(AppUpdateInstall.Idle, installer.state.value)
        assertTrue(sessions.mySessions.isEmpty())
    }

    @Test
    fun `without the file it fails, and Android's own installer gets the same one`() {
        files.keepOnly(null)
        installer.install(update)
        scope.runCurrent()
        assertEquals(AppUpdateInstall.Failed, installer.state.value)

        assertTrue(installer.openInstaller(update))
        assertEquals(listOf(files.checked(update)), opened)
    }

    @Test
    fun `asks Android whether it may install apps`() {
        val packages: PackageManager = context.packageManager
        shadowOf(packages).setCanRequestPackageInstalls(false)
        assertEquals(false, installer.isAllowed())

        shadowOf(packages).setCanRequestPackageInstalls(true)
        assertEquals(true, installer.isAllowed())
    }
}
