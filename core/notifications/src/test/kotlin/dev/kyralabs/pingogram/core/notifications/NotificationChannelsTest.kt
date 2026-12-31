package dev.kyralabs.pingogram.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.NotificationManager.IMPORTANCE_LOW
import android.app.NotificationManager.IMPORTANCE_NONE
import android.net.Uri
import android.provider.Settings
import dev.kyralabs.pingogram.core.notifications.AndroidChannelRules.Companion.UNREADABLE
import dev.kyralabs.pingogram.core.notifications.AndroidChannelRules.Companion.setOnlyByUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The channels of a new install and of an update from a version whose message channels did not vibrate
 * (`docs/adr/0057-notifications-that-vibrate.md`), with one account and two.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [AndroidChannelRules::class])
class NotificationChannelsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val names = mapOf(0 to "Ada Lovelace", 1 to "Grace Hopper")

    /** What the renderer does at each start with two accounts: the first account's channels, then everyone's. */
    private fun start() {
        val channels = NotificationChannels(context)
        channels.ensureCreated()
        channels.ensureCreated(slots = listOf(0, 1), names = names)
        channels.deleteUnused()
    }

    /** A message channel as versions up to 2.10.0 made it, and as the user left it ([change]). */
    private fun former(
        id: String,
        change: NotificationChannel.() -> Unit = {},
    ) {
        manager.createNotificationChannel(NotificationChannel(id, id, IMPORTANCE_HIGH))
        channel(id).change()
    }

    private fun allFormer() = FORMER.keys.forEach { former(it) }

    private fun channel(id: String): NotificationChannel = checkNotNull(manager.getNotificationChannel(id)) { id }

    private fun ids() = manager.notificationChannels.mapTo(HashSet()) { it.id }

    private fun assertMovedAll() = FORMER.keys.forEach { assertNull(it, manager.getNotificationChannel(it)) }

    @Test
    fun `on a new install messages, reminders and keyword alerts vibrate for every account, the rest as before`() {
        start()

        assertEquals(
            FORMER.values.toSet() + "incoming_calls",
            manager.notificationChannels.filter { it.shouldVibrate() }.mapTo(HashSet()) { it.id },
        )
        assertTrue(manager.notificationChannels.all { it.vibrationPattern == null })
    }

    @Test
    fun `an update moves untouched channels of both accounts to ones that vibrate`() {
        allFormer()

        start()

        assertMovedAll()
        FORMER.values.map(::channel).forEach {
            assertTrue(it.id, it.shouldVibrate())
            assertEquals(it.id, IMPORTANCE_HIGH, it.importance)
            assertEquals(it.id, Settings.System.DEFAULT_NOTIFICATION_URI, it.sound)
        }
        assertEquals("account_1", channel("private_messages_1").group)
    }

    @Test
    fun `an update keeps what the user had set, each account's apart`() {
        allFormer()
        channel("private_chats").apply {
            importance = IMPORTANCE_LOW
            setShowBadge(false)
        }
        channel("private_chats_1").apply {
            setSound(CHIME, audioAttributes)
            enableLights(true)
            lightColor = GREEN
            vibrationPattern = PATTERN
        }
        channel("groups_1").importance = IMPORTANCE_NONE
        channel("reminders").importance = IMPORTANCE_DEFAULT

        start()

        assertMovedAll()
        assertEquals(IMPORTANCE_LOW, channel("private_messages").importance)
        assertFalse(channel("private_messages").canShowBadge())
        with(channel("private_messages_1")) {
            assertEquals(IMPORTANCE_HIGH, importance)
            assertEquals(CHIME, sound)
            assertTrue(shouldShowLights())
            assertEquals(GREEN, lightColor)
            assertEquals(PATTERN.toList(), vibrationPattern.toList())
            assertTrue(canShowBadge())
        }
        assertEquals(IMPORTANCE_HIGH, channel("group_messages").importance)
        assertEquals(IMPORTANCE_NONE, channel("group_messages_1").importance)
        assertEquals(IMPORTANCE_DEFAULT, channel("reminder_alerts").importance)
    }

    @Test
    fun `a channel whose sound the user took away stays without vibration`() {
        former("private_chats") { setSound(null, null) }
        former("groups") {
            setSound(null, null)
            enableVibration(true)
        }

        start()

        assertNull(channel("private_messages").sound)
        assertFalse(channel("private_messages").shouldVibrate())
        assertTrue(channel("group_messages").shouldVibrate())
    }

    @Test
    fun `a sound Android refuses gives way to the phone's own, the rest is kept`() {
        former("private_chats") {
            setSound(UNREADABLE, audioAttributes)
            setShowBadge(false)
        }

        start()

        assertEquals(Settings.System.DEFAULT_NOTIFICATION_URI, channel("private_messages").sound)
        assertFalse(channel("private_messages").canShowBadge())
        assertNull(manager.getNotificationChannel("private_chats"))
    }

    @Test
    fun `an update with only some of the old channels moves those and makes the others`() {
        former("groups_1") { importance = IMPORTANCE_LOW }

        start()

        assertMovedAll()
        assertTrue(ids().containsAll(FORMER.values))
        assertEquals(IMPORTANCE_LOW, channel("group_messages_1").importance)
        assertEquals(IMPORTANCE_HIGH, channel("group_messages").importance)
    }

    @Test
    fun `what the user sets after the update stays at the next starts, even if an old channel is still there`() {
        allFormer()
        start()
        channel("private_messages").importance = IMPORTANCE_LOW
        channel("private_messages").enableVibration(false)
        former("private_chats")
        former("groups") {
            importance = IMPORTANCE_LOW
            setBypassDnd(true)
        }

        start()

        assertMovedAll()
        assertEquals(IMPORTANCE_LOW, channel("private_messages").importance)
        assertFalse(channel("private_messages").shouldVibrate())
        assertEquals(IMPORTANCE_HIGH, channel("group_messages").importance)
    }

    @Test
    fun `a notification that shows during the update stays, silently, in the new channel`() {
        allFormer()
        val shown =
            Notification
                .Builder(context, "reminders")
                .setContentTitle("Reminder")
                .setSmallIcon(1)
                .build()
        manager.notify("reminder", 5, shown)

        start()

        val moved = manager.activeNotifications.single()
        assertEquals("reminder" to 5, moved.tag to moved.id)
        assertEquals("reminder_alerts", moved.notification.channelId)
        assertEquals("Reminder", moved.notification.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(moved.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test
    fun `a chat the user silenced in Android's settings stays silent`() {
        former("private_chats")
        former("private_chats : chat_100") {
            setConversationId("private_chats", "chat_100")
            importance = IMPORTANCE_LOW
        }

        start()

        val chat = checkNotNull(manager.getNotificationChannel("private_messages", "chat_100"))
        assertEquals("private_messages", chat.parentChannelId)
        assertEquals(IMPORTANCE_LOW, chat.importance)
        assertNull(manager.getNotificationChannel("private_chats : chat_100"))
        assertEquals(IMPORTANCE_HIGH, channel("private_messages").importance)
    }

    @Test
    fun `a channel with a choice only the user can make stays in use, until the user takes that back`() {
        former("private_chats") { lockscreenVisibility = Notification.VISIBILITY_SECRET }
        former("groups") { setBypassDnd(true) }
        former("private_chats_1")
        former("private_chats_1 : chat_1_100") {
            setConversationId("private_chats_1", "chat_1_100")
            setOnlyByUser("setImportantConversation", true)
        }

        start()

        assertEquals("private_chats", ConversationNotificationBuilder(context).locked(alert = true).channelId)
        assertEquals("groups", PingogramChannel.Groups.idInUse(context))
        assertEquals("private_chats_1", PingogramChannel.PrivateChats.idInUse(context, slot = 1))
        assertEquals("group_messages_1", PingogramChannel.Groups.idInUse(context, slot = 1))
        assertTrue(ids().none { it in setOf("private_messages", "group_messages", "private_messages_1") })
        assertEquals(Notification.VISIBILITY_SECRET, channel("private_chats").lockscreenVisibility)

        channel("groups").setBypassDnd(false)
        start()

        assertEquals("group_messages", PingogramChannel.Groups.idInUse(context))
        assertNull(manager.getNotificationChannel("groups"))
    }

    @Test
    fun `an account that left before the update leaves no old channels behind`() {
        allFormer()

        NotificationChannels(context).apply {
            ensureCreated(slots = listOf(0), names = emptyMap())
            deleteUnused()
        }

        assertMovedAll()
        assertNotNull(manager.getNotificationChannel("private_messages"))
        assertNull(manager.getNotificationChannel("private_messages_1"))
    }

    private companion object {
        /** The old channels of two accounts and the app, with the ones that take their place. */
        val FORMER =
            mapOf(
                "private_chats" to "private_messages",
                "private_chats_1" to "private_messages_1",
                "groups" to "group_messages",
                "groups_1" to "group_messages_1",
                "reminders" to "reminder_alerts",
                "keyword_alerts" to "keyword_matches",
            )
        val CHIME: Uri = Uri.parse("content://media/internal/audio/media/30")
        const val GREEN = 0xFF00FF00.toInt()
        val PATTERN = longArrayOf(0, 100, 50, 100)
    }
}
