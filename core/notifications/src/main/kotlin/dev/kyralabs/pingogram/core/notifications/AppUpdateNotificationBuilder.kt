package dev.kyralabs.pingogram.core.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * The notifications of an update's download ([AppUpdateWorker]), in the "Transfers" channel like the files the user
 * downloads: while it runs, how much is there, with "Cancel" ([running]); once it ended, that the update can be
 * installed or could not be downloaded ([finished]). Silent, low importance; tapping opens the app.
 */
internal class AppUpdateNotificationBuilder(
    private val context: Context,
) {
    /** The running download of [versionName]: [bytes] of [size], null while nothing is known yet. */
    fun running(
        versionName: String,
        bytes: Long?,
        size: Long,
        cancel: PendingIntent,
    ): Notification {
        val permille = if (bytes == null || size <= 0) 0 else (bytes * PROGRESS_MAX / size).toInt()
        val builder =
            base()
                .setContentTitle(context.getString(R.string.app_update_notification_downloading, versionName))
                .setContentText(bytes?.let { sizes(it, size) })
                .addAction(0, context.getString(R.string.transfer_cancel), cancel)
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            builder.setStyle(
                NotificationCompat
                    .ProgressStyle()
                    .addProgressSegment(NotificationCompat.ProgressStyle.Segment(PROGRESS_MAX))
                    .setProgress(permille)
                    .setProgressIndeterminate(bytes == null),
            )
        } else {
            builder.setProgress(PROGRESS_MAX, permille, bytes == null)
        }
        return builder.build()
    }

    /** Shows [notification] of the running download, with the permission to post (Android 13+). */
    @SuppressLint("MissingPermission")
    fun update(notification: Notification) {
        if (canPost()) NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    /**
     * Says that the download of [versionName] ended. Under its own tag, so ending the foreground service, which removes
     * the running notification, leaves it.
     */
    @SuppressLint("MissingPermission")
    fun finished(
        versionName: String,
        isReady: Boolean,
    ) {
        if (!canPost()) return
        val title = if (isReady) R.string.app_update_notification_ready else R.string.app_update_notification_failed
        val notification = base().setContentTitle(context.getString(title, versionName)).setAutoCancel(true).build()
        NotificationManagerCompat.from(context).notify(FINISHED_TAG, NOTIFICATION_ID, notification)
    }

    /** Takes back what [finished] said. */
    fun clearFinished() = NotificationManagerCompat.from(context).cancel(FINISHED_TAG, NOTIFICATION_ID)

    private fun base(): NotificationCompat.Builder =
        NotificationCompat
            .Builder(context, PingogramChannel.Transfers.id)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.notification_accent))
            .setContentIntent(NotificationIntents.openAppPendingIntent(context))
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)

    /** "31 MB of 54 MB". */
    private fun sizes(
        bytes: Long,
        size: Long,
    ): String =
        context.getString(
            R.string.transfer_progress,
            Formatter.formatShortFileSize(context, bytes),
            Formatter.formatShortFileSize(context, size),
        )

    private fun canPost(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        /** Beside [NotificationActionWorker]'s (1) and [TransferNotificationBuilder]'s (2). */
        const val NOTIFICATION_ID = 3

        /** The tag of the notification that the download ended. */
        const val FINISHED_TAG = "app_update"

        /** The progress bar's steps, as the transfers'. */
        const val PROGRESS_MAX = 1000
    }
}
