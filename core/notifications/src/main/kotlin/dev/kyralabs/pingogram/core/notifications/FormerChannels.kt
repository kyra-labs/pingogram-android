package dev.kyralabs.pingogram.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

/**
 * Moves the channels of earlier versions ([PingogramChannel.formerId]) to the ones that took their place
 * (`docs/adr/0058-notifications-that-vibrate.md`): Android never changes a channel's vibration once it exists, so a new
 * channel gets what the user had set on the old one, and the old one goes. That happens once, as an old channel is gone
 * after it; one with a setting that only the user can make ([isFixed]) stays in use as it is.
 */
internal class FormerChannels(
    private val context: Context,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Moves the former channels of the accounts in [slots] and the app's own; the ids of those that stay in use. */
    fun move(slots: List<Int>): Set<String> {
        val existing = manager.notificationChannels.associateBy { it.id }
        return PingogramChannel.entries
            .flatMap { channel ->
                (if (channel.perAccount) slots else listOf(0)).mapNotNull { slot ->
                    existing[channel.formerIdFor(slot)]?.takeUnless { move(it, channel.idFor(slot), existing) }?.id
                }
            }.toSet()
    }

    /** Moves [former] and the chats set apart in it to channel [id]; false if it stays, as something in it is fixed. */
    private fun move(
        former: NotificationChannel,
        id: String,
        existing: Map<String, NotificationChannel>,
    ): Boolean {
        val conversations = existing.values.filter { it.parentId == former.id }
        // The new channel exists already where an earlier move was cut short, before the old one went.
        if (id !in existing) {
            if ((conversations + former).any { it.isFixed }) return false
            manager.createNotificationChannel(former.copy(id))
        }
        conversations.forEach { moveConversation(it, id, existing.keys) }
        val showing = manager.activeNotifications.filter { it.notification.channelId == former.id }
        (conversations + former).forEach { manager.deleteNotificationChannel(it.id) }
        showing.forEach { postAgain(it, id) }
        return true
    }

    /** What the user set for one chat (Android 11's conversations) is a channel under the chats' own: it moves too. */
    private fun moveConversation(
        conversation: NotificationChannel,
        parentId: String,
        existing: Set<String>,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val conversationId = conversation.conversationId ?: return
        val id = "$parentId : $conversationId"
        if (id !in existing) {
            val moved = conversation.copy(id).apply { setConversationId(parentId, conversationId) }
            manager.createNotificationChannel(moved)
        }
    }

    /**
     * Posts [shown] in channel [id], after its old channel took it away. To Android it is a new notification, so it is
     * silent as [NotificationCompat.Builder.setSilent] makes one: by its group, which it keeps, or one made up for it.
     */
    private fun postAgain(
        shown: StatusBarNotification,
        id: String,
    ) {
        val notification = shown.notification
        val isSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val moved =
            Notification.Builder
                .recoverBuilder(context, notification)
                .setChannelId(id)
                .setGroup(notification.group ?: NotificationCompat.GROUP_KEY_SILENT)
                .setGroupAlertBehavior(
                    if (isSummary) Notification.GROUP_ALERT_CHILDREN else Notification.GROUP_ALERT_SUMMARY,
                ).build()
        manager.notify(shown.tag, shown.id, moved)
    }

    /**
     * This channel's settings under [id], now vibrating, but for one whose sound the user took away: that one was made
     * quiet, and stays as it was.
     */
    private fun NotificationChannel.copy(id: String): NotificationChannel {
        val old = this
        return NotificationChannel(id, old.name, old.importance).apply {
            description = old.description
            group = old.group
            setShowBadge(old.canShowBadge())
            setSound(old.sound, old.audioAttributes)
            enableLights(old.shouldShowLights())
            lightColor = old.lightColor
            vibrationPattern = old.vibrationPattern
            enableVibration(old.shouldVibrate() || (old.sound ?: Uri.EMPTY) != Uri.EMPTY)
        }
    }

    /**
     * Whether the user made a setting here that Android drops from a channel an app creates: what shows on the lock
     * screen, "Override Do Not Disturb", a chat's "Priority" or "Not a conversation", and a sound of the user's own.
     */
    private val NotificationChannel.isFixed: Boolean
        get() =
            lockscreenVisibility != LOCK_SCREEN_AS_THE_PHONE ||
                canBypassDnd() ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isImportantConversation) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isDemoted) ||
                !hasReadableSound

    /**
     * Whether Pingogram can open this channel's sound, if it has one: Android puts the phone's notification sound in
     * place of one that the app cannot read, such as a file the user picked.
     */
    private val NotificationChannel.hasReadableSound: Boolean
        get() {
            val sound = sound ?: return true
            if (sound == Uri.EMPTY || sound == Settings.System.DEFAULT_NOTIFICATION_URI) return true
            return runCatching { context.contentResolver.openInputStream(sound)?.use { true } }.getOrNull() == true
        }

    private val NotificationChannel.parentId: String?
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) parentChannelId else null

    private companion object {
        /** The user set nothing here: `Ranking.VISIBILITY_NO_OVERRIDE`, whose name is public only from Android 12. */
        const val LOCK_SCREEN_AS_THE_PHONE = -1000
    }
}
