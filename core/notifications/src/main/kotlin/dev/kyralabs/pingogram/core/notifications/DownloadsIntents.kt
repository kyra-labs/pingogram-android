package dev.kyralabs.pingogram.core.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens the Downloads page (`REQUIREMENTS.md` "Downloads"), the transfers notification's tap while files download: the
 * app's launcher activity with [Intent.ACTION_VIEW] and a `pingogram://downloads` data URI, which the activity reads
 * back with [opensDownloads].
 */
object DownloadsIntents {
    /** The transfers notification's tap; immutable, as nothing fills it in. */
    fun openDownloadsPendingIntent(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { intent ->
            intent.action = Intent.ACTION_VIEW
            intent.removeCategory(Intent.CATEGORY_LAUNCHER)
            intent.data =
                Uri
                    .Builder()
                    .scheme(NotificationIntents.SCHEME)
                    .authority(DOWNLOADS_HOST)
                    .build()
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

    /** Whether [intent] opens the Downloads page ([openDownloadsPendingIntent]), not replayed from the recent apps. */
    fun opensDownloads(intent: Intent?): Boolean =
        intent != null &&
            intent.action == Intent.ACTION_VIEW &&
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 &&
            intent.data?.scheme == NotificationIntents.SCHEME &&
            intent.data?.host == DOWNLOADS_HOST

    private const val DOWNLOADS_HOST = "downloads"
}
