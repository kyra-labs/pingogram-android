package dev.kyralabs.pingogram.feature.calls.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Posts the call's notification where Android lets the app post it itself. Android takes a call-style notification
 * only from a foreground service or with a full-screen intent, and throws otherwise. So while [CallService] runs in
 * the foreground ([show]'s `serviceForeground`) the notification goes as it is, as the service's. Before the service
 * gets there (starting it takes a moment), after it stopped, or where it could not start, only a ringing call's with
 * its full-screen intent goes; a ringing call without one rings as a plain heads-up notification (`headsUp`); anything
 * else waits for the service, which shows the call's notification as it enters the foreground.
 */
internal class CallNotificationPoster(
    private val notifier: CallNotifier,
) {
    /** Shows [notification], or the ringing call's [headsUp] in its place, where Android lets the app post it. */
    suspend fun show(
        notification: Notification,
        serviceForeground: Boolean,
        headsUp: (suspend () -> Notification)?,
    ) {
        when {
            serviceForeground || notification.fullScreenIntent != null -> post(notification)
            headsUp != null -> post(headsUp())
        }
    }

    fun cancel() = notifier.cancel()

    /**
     * At the app's start: a call's notification left from an earlier process that ended mid-call (a crash) would stay
     * with its timer running; it goes unless a call or voice chat goes on ([callGoingOn]).
     */
    fun clearLeftover(callGoingOn: Boolean) {
        if (!callGoingOn) notifier.cancel()
    }

    // Android may refuse it still: the service can leave the foreground between the check and the post.
    private fun post(notification: Notification) {
        try {
            notifier.notify(notification)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Call notification not posted: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        const val TAG = "CallNotifications"
    }
}

/** Where the call's notification goes: [CallNotifications.ID]. */
internal interface CallNotifier {
    fun notify(notification: Notification)

    fun cancel()
}

/** [CallNotifier] by the system's notification manager. */
internal class SystemCallNotifier(
    private val context: Context,
) : CallNotifier {
    private val manager = NotificationManagerCompat.from(context)

    @SuppressLint("MissingPermission") // Checked first: without it Android drops the notification anyway.
    override fun notify(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        manager.notify(CallNotifications.ID, notification)
    }

    override fun cancel() = manager.cancel(CallNotifications.ID)
}
