package dev.kyralabs.pingogram.core.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens the Update page (`docs/adr/0056-in-app-updater.md`), the tap of an update's download notification: the app's
 * launcher activity with [Intent.ACTION_VIEW] and a `pingogram://update` data URI, which the activity reads back with
 * [opensUpdate].
 */
object AppUpdateIntents {
    /** The notification's tap; immutable, as nothing fills it in. */
    fun openUpdatePendingIntent(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { intent ->
            intent.action = Intent.ACTION_VIEW
            intent.removeCategory(Intent.CATEGORY_LAUNCHER)
            intent.data =
                Uri
                    .Builder()
                    .scheme(NotificationIntents.SCHEME)
                    .authority(UPDATE_HOST)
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

    /** Whether [intent] opens the Update page ([openUpdatePendingIntent]), not replayed from the recent apps. */
    fun opensUpdate(intent: Intent?): Boolean =
        intent != null &&
            intent.action == Intent.ACTION_VIEW &&
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 &&
            intent.data?.scheme == NotificationIntents.SCHEME &&
            intent.data?.host == UPDATE_HOST

    private const val UPDATE_HOST = "update"
}
