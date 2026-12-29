package dev.kyralabs.pingogram.core.notifications

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Says that Pingogram is updated, as Android closes the app to replace it and doesn't let it open itself again. In a
 * channel of its own, "App updates", which is made here: a build that never updates itself has none.
 */
class AppUpdatedNotification(
    private val context: Context,
) {
    private val download = AppUpdateNotificationBuilder(context)

    @SuppressLint("MissingPermission")
    fun show(versionName: String) {
        if (!download.canPost()) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.notification_channel_app_updates))
                .setDescription(context.getString(R.string.notification_channel_app_updates_description))
                .setShowBadge(false)
                .build(),
        )
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(context, R.color.notification_accent))
                .setContentTitle(context.getString(R.string.app_updated_notification_title))
                .setContentText(context.getString(R.string.app_updated_notification_text, versionName))
                .setContentIntent(NotificationIntents.openAppPendingIntent(context))
                .setAutoCancel(true)
                .build()
        manager.notify(TAG, AppUpdateNotificationBuilder.NOTIFICATION_ID, notification)
    }

    /** "Ready to install" is no longer true. */
    fun clearDownloaded() = download.clearFinished()

    internal companion object {
        const val CHANNEL_ID = "app_updates"
        const val TAG = "app_updated"
    }
}
