package dev.kyralabs.pingogram.core.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What Pingogram says once it has updated itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class AppUpdatedNotificationTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val updated = AppUpdatedNotification(context)

    @Before
    fun setUp() {
        context.registerLauncherActivity()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun shown(): Notification? =
        shadowOf(manager)
            .getNotification(AppUpdatedNotification.TAG, AppUpdateNotificationBuilder.NOTIFICATION_ID)

    @Test
    fun `says the version, in its own channel, and opens the app`() {
        updated.show("2.10.0")

        val notification = checkNotNull(shown())
        assertEquals("Pingogram is updated", shadowOf(notification).contentTitle.toString())
        assertEquals("You now have version 2.10.0", shadowOf(notification).contentText.toString())
        assertEquals("App updates", manager.getNotificationChannel(notification.channelId).name.toString())
        assertEquals(Intent.ACTION_MAIN, shadowOf(notification.contentIntent).savedIntent.action)
    }

    @Test
    fun `the channel is there only once there is something to say`() {
        updated.clearDownloaded()

        assertNull(manager.getNotificationChannel(AppUpdatedNotification.CHANNEL_ID))
    }

    @Test
    fun `takes back that the update is ready to install`() {
        AppUpdateNotificationBuilder(context).finished("2.10.0", isReady = true)

        updated.clearDownloaded()

        assertEquals(0, shadowOf(manager).size())
    }

    @Test
    @Config(sdk = [35])
    fun `says nothing without the permission`() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        updated.show("2.10.0")

        assertNull(shown())
    }
}
