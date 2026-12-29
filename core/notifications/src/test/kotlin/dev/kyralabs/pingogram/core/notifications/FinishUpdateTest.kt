package dev.kyralabs.pingogram.core.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateDownloads
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** What happens once Android has replaced the app, by whomever: the file goes, and "ready to install" with it. */
@RunWith(RobolectricTestRunner::class)
class FinishUpdateTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val notifications = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
    private val downloads = FakeAppUpdateDownloads()

    @Before
    fun setUp() {
        context.registerLauncherActivity()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AppUpdateNotificationBuilder(context).finished("2.10.0", isReady = true)
        assertEquals(listOf("Pingogram 2.10.0 is ready to install"), titles())
    }

    private fun titles() = notifications.allNotifications.map { shadowOf(it).contentTitle.toString() }

    private fun finish(installer: String?) =
        runTest { finishUpdate(context, AppInfo("2.10.0", installer = installer), downloads) }

    @Test
    fun `installed by Pingogram itself, it says so`() {
        finish(installer = context.packageName)

        assertEquals(listOf("Pingogram is updated"), titles())
        assertEquals(listOf("keep null"), downloads.calls)
    }

    @Test
    fun `installed through adb, it only tidies up`() = assertOnlyTidiesUp(installer = null)

    @Test
    fun `installed by hand, it only tidies up`() = assertOnlyTidiesUp("com.google.android.packageinstaller")

    @Test
    fun `installed by another app, it only tidies up`() = assertOnlyTidiesUp("dev.imranr.obtainium")

    private fun assertOnlyTidiesUp(installer: String?) {
        finish(installer)

        assertEquals(emptyList<String>(), titles())
        assertEquals(listOf("keep null"), downloads.calls)
    }
}
