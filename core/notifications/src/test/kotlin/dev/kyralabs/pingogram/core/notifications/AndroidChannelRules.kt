package dev.kyralabs.pingogram.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.net.Uri
import android.service.notification.NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * What Android's `PreferencesHelper` and `NotificationManagerService` do with an app's channels beyond Robolectric's
 * manager, which already keeps the settings of a channel that exists: a new channel loses the settings only the user
 * can make, one with a sound the app cannot read ([UNREADABLE]) is refused, and a deleted channel takes its
 * notifications along.
 */
@Implements(NotificationManager::class)
class AndroidChannelRules : ShadowNotificationManager() {
    @Implementation
    override fun createNotificationChannel(channel: NotificationChannel) {
        if (notificationChannels.none { (it as NotificationChannel).id == channel.id }) {
            if (channel.sound == UNREADABLE) throw SecurityException("No permission to read the sound")
            channel.setBypassDnd(false)
            channel.lockscreenVisibility = VISIBILITY_NO_OVERRIDE
            channel.setOnlyByUser("setImportantConversation", false)
            channel.setOnlyByUser("setDemoted", false)
        }
        super.createNotificationChannel(channel)
    }

    @Implementation
    override fun deleteNotificationChannel(channelId: String) {
        activeNotifications
            .filter { it.notification.channelId == channelId }
            .forEach { cancel(it.tag, it.id) }
        super.deleteNotificationChannel(channelId)
    }

    companion object {
        val UNREADABLE: Uri = Uri.parse("content://media/external/audio/media/7")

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
