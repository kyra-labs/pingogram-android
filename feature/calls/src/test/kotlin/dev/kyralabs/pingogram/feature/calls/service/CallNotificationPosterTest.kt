package dev.kyralabs.pingogram.feature.calls.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Android takes a call-style notification only from a foreground service or with a full-screen intent, and throws
 * otherwise: the call's notification goes only where it may, a ringing call without either rings as a heads-up
 * notification, a refusal never ends the app, and one left from an earlier process goes at the start.
 */
@RunWith(RobolectricTestRunner::class)
class CallNotificationPosterTest {
    private val context = RuntimeEnvironment.getApplication()
    private val notifier = FakeCallNotifier()
    private val poster = CallNotificationPoster(notifier)

    private val intent =
        PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_VIEW), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(fullScreen: Boolean = false): Notification =
        NotificationCompat
            .Builder(context, "calls")
            .setContentTitle("call")
            .apply { if (fullScreen) setFullScreenIntent(intent, true) }
            .build()

    private val headsUp = notification()

    @Test
    fun `an ongoing call before the service is in the foreground waits for it`() =
        runTest {
            poster.show(notification(), serviceForeground = false, headsUp = null)

            assertTrue(notifier.posted.isEmpty())
        }

    @Test
    fun `an ongoing call while the service is in the foreground shows`() =
        runTest {
            val ongoing = notification()

            poster.show(ongoing, serviceForeground = true, headsUp = null)

            assertEquals(listOf(ongoing), notifier.posted)
        }

    @Test
    fun `after the service stopped nothing more is posted`() =
        runTest {
            poster.show(notification(), serviceForeground = true, headsUp = null)

            poster.show(notification(), serviceForeground = false, headsUp = null)

            assertEquals(1, notifier.posted.size)
        }

    @Test
    fun `a ringing call with a full-screen intent shows without the service`() =
        runTest {
            val incoming = notification(fullScreen = true)

            poster.show(incoming, serviceForeground = false, headsUp = { headsUp })

            assertEquals(listOf(incoming), notifier.posted)
        }

    @Test
    fun `a ringing call without a full-screen intent or the service rings as a heads-up notification`() =
        runTest {
            poster.show(notification(), serviceForeground = false, headsUp = { headsUp })

            assertEquals(1, notifier.posted.size)
            assertSame(headsUp, notifier.posted.single())
        }

    @Test
    fun `a ringing call while the service is in the foreground keeps its call style`() =
        runTest {
            val incoming = notification()

            poster.show(incoming, serviceForeground = true, headsUp = { headsUp })

            assertSame(incoming, notifier.posted.single())
        }

    @Test
    fun `Android refusing the notification does not end the app`() =
        runTest {
            notifier.refuse = true

            poster.show(notification(), serviceForeground = true, headsUp = null)

            assertTrue(notifier.posted.isEmpty())
        }

    @Test
    fun `at the start a notification left from an earlier process goes`() {
        poster.clearLeftover(callGoingOn = false)

        assertEquals(1, notifier.cancelled)
    }

    @Test
    fun `at the start a call going on keeps its notification`() {
        poster.clearLeftover(callGoingOn = true)

        assertEquals(0, notifier.cancelled)
    }

    private class FakeCallNotifier : CallNotifier {
        val posted = mutableListOf<Notification>()
        var cancelled = 0
        var refuse = false

        override fun notify(notification: Notification) {
            require(!refuse) { "Not posted" }
            posted += notification
        }

        override fun cancel() {
            cancelled++
        }
    }
}
