package dev.kyralabs.pingogram.core.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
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

/** What the notifications of an update's download say. */
@RunWith(RobolectricTestRunner::class)
class AppUpdateNotificationBuilderTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val cancel = PendingIntent.getBroadcast(context, 0, Intent("cancel"), PendingIntent.FLAG_IMMUTABLE)
    private val notifications = AppUpdateNotificationBuilder(context)

    @Before
    fun setUp() {
        context.registerLauncherActivity()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun running(bytes: Long?) = notifications.running("2.10.0", bytes, size = 54_000_000, cancel)

    private fun title(notification: Notification) = shadowOf(notification).contentTitle?.toString()

    private fun finished(isReady: Boolean): Notification? {
        notifications.finished("2.10.0", isReady)
        return shadowOf(manager)
            .getNotification(AppUpdateNotificationBuilder.FINISHED_TAG, AppUpdateNotificationBuilder.NOTIFICATION_ID)
    }

    @Test
    @Config(sdk = [26, 35])
    fun `the running download says how far it is, and can be cancelled`() {
        val notification = running(bytes = 27_000_000)

        assertEquals("Downloading Pingogram 2.10.0", title(notification))
        assertEquals("27 MB of 54 MB", shadowOf(notification).contentText.toString())
        assertEquals(500, notification.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(false, notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertEquals("Cancel", notification.actions.single().title)
        assertEquals(PingogramChannel.Transfers.id, notification.channelId)
    }

    @Test
    @Config(sdk = [26, 35])
    fun `before the first byte it only says that it runs`() {
        val notification = running(bytes = null)

        assertNull(shadowOf(notification).contentText)
        assertEquals(true, notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    }

    @Test
    fun `the end says whether the update can be installed`() {
        assertEquals("Pingogram 2.10.0 is ready to install", finished(isReady = true)?.let(::title))
        assertEquals("Couldn't download Pingogram 2.10.0", finished(isReady = false)?.let(::title))
    }

    @Test
    @Config(sdk = [35])
    fun `without the permission nothing is posted`() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        notifications.update(running(bytes = 1))

        assertNull(shadowOf(manager).getNotification(AppUpdateNotificationBuilder.NOTIFICATION_ID))
        assertNull(finished(isReady = true))
    }
}
