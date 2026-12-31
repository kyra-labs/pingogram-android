package dev.kyralabs.pingogram.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE
import android.service.notification.StatusBarNotification
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * What Android's `PreferencesHelper` and `NotificationManagerService` do with an app's channels beyond Robolectric's
 * manager, which already keeps the settings of a channel that exists:
 *
 * - A new channel loses the settings only the user can make, and a sound the app cannot read ([UNREADABLE]).
 * - A notification waits before it shows ([showWaiting]), while a deleted channel takes its own away at once, and with
 *   a bundle's summary also what waits for that bundle. What then shows for the first time alerts ([alerted]).
 */
@Implements(NotificationManager::class)
class AndroidChannelRules : ShadowNotificationManager() {
    private val waiting = mutableListOf<Waiting>()

    /** The tags of the notifications that rang or vibrated. */
    val alerted = mutableListOf<String?>()

    @Implementation
    override fun notify(
        tag: String?,
        id: Int,
        notification: Notification,
    ) {
        waiting += Waiting(tag, id, notification)
    }

    /** Copies, as everything that comes from Android's own process: changing one leaves what shows alone. */
    @Implementation
    override fun getActiveNotifications(): Array<StatusBarNotification> =
        super.getActiveNotifications().map { it.clone() }.toTypedArray()

    /** Shows what waits, as Android does once the notification assistant had its time. */
    fun showWaiting() {
        waiting.forEach { (tag, id, notification) ->
            val isUpdate = activeNotifications.any { it.tag == tag && it.id == id }
            val onlyOnce = notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
            if (!(isUpdate && onlyOnce) && !notification.isSilencedByGroup) alerted += tag
            super.notify(tag, id, notification)
        }
        waiting.clear()
    }

    @Implementation
    override fun createNotificationChannel(channel: NotificationChannel) {
        if (notificationChannels.none { (it as NotificationChannel).id == channel.id }) {
            if (channel.sound == UNREADABLE) {
                channel.setSound(Settings.System.DEFAULT_NOTIFICATION_URI, channel.audioAttributes)
            }
            channel.setBypassDnd(false)
            channel.lockscreenVisibility = VISIBILITY_NO_OVERRIDE
            channel.setOnlyByUser("setImportantConversation", false)
            channel.setOnlyByUser("setDemoted", false)
        }
        super.createNotificationChannel(channel)
    }

    @Implementation
    override fun deleteNotificationChannel(channelId: String) {
        val gone = activeNotifications.filter { it.notification.channelId == channelId }
        gone.forEach { cancel(it.tag, it.id) }
        waiting.removeAll { it.notification.channelId == channelId }
        val bundles = gone.map { it.notification }.filter { it.isSummary }.map { it.group }
        activeNotifications.filter { it.notification.isIn(bundles) }.forEach { cancel(it.tag, it.id) }
        waiting.removeAll { it.notification.isIn(bundles) }
        super.deleteNotificationChannel(channelId)
    }

    private data class Waiting(
        val tag: String?,
        val id: Int,
        val notification: Notification,
    )

    companion object {
        val UNREADABLE: Uri = Uri.parse("content://media/external/audio/media/7")

        private val Notification.isSummary: Boolean get() = flags and Notification.FLAG_GROUP_SUMMARY != 0

        /** `Notification.suppressAlertingDueToGrouping`. */
        private val Notification.isSilencedByGroup: Boolean
            get() =
                group != null &&
                    groupAlertBehavior ==
                    if (isSummary) Notification.GROUP_ALERT_CHILDREN else Notification.GROUP_ALERT_SUMMARY

        private fun Notification.isIn(bundles: List<String?>) = !isSummary && group != null && group in bundles

        /** Calls [setter], which is Android's own, as its settings do when the user makes the choice. */
        fun NotificationChannel.setOnlyByUser(
            setter: String,
            value: Boolean,
        ) {
            ReflectionHelpers.callInstanceMethod<Unit>(
                this,
                setter,
                ClassParameter.from(Boolean::class.javaPrimitiveType, value),
            )
        }
    }
}
