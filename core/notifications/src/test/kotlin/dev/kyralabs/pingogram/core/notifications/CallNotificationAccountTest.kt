package dev.kyralabs.pingogram.core.notifications

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.ColorSource
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.testing.FakeAppearanceRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Whose chat and picture a voice chat's notification shows, with two accounts on the device
 * (`docs/adr/0031-multiple-accounts.md`): those of the account it was joined from, whichever account shows.
 */
@OptIn(ExperimentalCoroutinesApi::class) // runCurrent
@RunWith(RobolectricTestRunner::class)
class CallNotificationAccountTest {
    private lateinit var first: SwitchedAccount
    private lateinit var second: SwitchedAccount

    /** What the screens show now: the builder asks at each use. */
    private lateinit var shown: SwitchedAccount

    private suspend fun TestScope.builder(): CallNotificationBuilder {
        first = SwitchedAccount(this, slot = 0, title = "First account's chat")
        second = SwitchedAccount(this, slot = 1, title = "Second account's chat")
        runCurrent()
        first.announceChat()
        second.announceChat()
        runCurrent()
        shown = first
        val graphs = FakeAccountGraphs(persistentListOf(first.graph, second.graph))
        val appearance = FakeAppearanceRepository(AppearanceSettings(colorSource = ColorSource.Basic))
        val context = first.harness.context
        return CallNotificationBuilder(
            context = context,
            graphs = graphs,
            accountAvatars = AccountAvatars(context, graphs, appearance, StandardTestDispatcher(testScheduler)),
            shownUsers = { shown.harness.users },
            shownChats = { shown.harness.chats },
            shownFiles = { shown.files },
            focus = first.harness.focus,
        )
    }

    private suspend fun TestScope.voiceChat(
        builder: CallNotificationBuilder,
        slot: Int?,
    ): String {
        val context = first.harness.context
        val intent = PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_VIEW), PendingIntent.FLAG_IMMUTABLE)
        val notification = builder.voiceChat(SwitchedAccount.CHAT, "Connected", null, intent, intent, slot)
        runCurrent()
        return notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    }

    @Test
    fun `a voice chat's notification names and draws the chat of the account it was joined from`() =
        runTest {
            val builder = builder()
            // Joined from the second account; the first is on the screens.
            val title = voiceChat(builder, slot = 1)

            assertEquals("Second account's chat", title)
            assertEquals(false to true, first.photoAsked to second.photoAsked)
        }

    @Test
    fun `it stays with that account when the user switches accounts during the voice chat`() =
        runTest {
            val builder = builder()
            voiceChat(builder, slot = 0)
            shown = second

            assertEquals("First account's chat", voiceChat(builder, slot = 0))
            assertEquals(true to false, first.photoAsked to second.photoAsked)
        }

    @Test
    fun `without an account, as in the demo, it shows what is on the screens now, not at the start`() =
        runTest {
            val builder = builder()
            assertEquals("First account's chat", voiceChat(builder, slot = null))
            shown = second

            assertEquals("Second account's chat", voiceChat(builder, slot = null))
            assertEquals(true to true, first.photoAsked to second.photoAsked)
        }
}
