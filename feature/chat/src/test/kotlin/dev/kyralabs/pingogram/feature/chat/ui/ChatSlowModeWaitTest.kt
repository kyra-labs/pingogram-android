package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.snapshots.Snapshot
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.domain.model.BotButtonStyle
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.KeyboardButton
import dev.kyralabs.pingogram.core.domain.model.KeyboardButtonType
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.ReplyMarkup
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.domain.model.UserType
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.SUPERGROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.outgoing
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.supergroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonPosition
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.panel.sticker
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** A group's slow mode wait in [ChatViewModel]: nothing new is sent while it runs; everything else goes on. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatSlowModeWaitTest : ChatViewModelHarness() {
    private val time = TestTimeSource()
    private val wait = SlowMode(delaySeconds = 30, sendAllowedAt = time.markNow() + 20.seconds)

    /** A view model of a supergroup in [mode], whose [ChatViewModel.sendWaiting] is collected, as by the screen. */
    private fun TestScope.group(
        mode: SlowMode? = wait,
        markup: ReplyMarkup? = null,
    ): ChatViewModel {
        mode?.let { slowModes.slowModes[CLUB] = it }
        users.setUsers(user(ME), user(ADA, firstName = "Ada"), user(BOT, type = UserType.Bot))
        groups.supergroupMap.value = mapOf(SUPERGROUP_ID to supergroup(memberCount = 3, isChannel = false))
        val keyboardMessage = message(KEYBOARD, CLUB, sender = MessageSender.User(BOT)).copy(replyMarkup = markup)
        val club = chat(id = CLUB, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false), title = "Club")
        chats.setChats(if (markup == null) club else club.copy(replyMarkupMessageId = KEYBOARD))
        val shown = if (markup == null) history(outgoing(1, CLUB)) else history(outgoing(1, CLUB), keyboardMessage)
        messages.setHistory(CLUB, shown)
        val viewModel = viewModel(CLUB)
        val screen = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(screen) { viewModel.sendWaiting.collect {} }
        backgroundScope.launch(screen) { viewModel.botReply.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.type(
        viewModel: ChatViewModel,
        text: String,
    ) {
        viewModel.composerText.state.edit { replace(0, length, text) }
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    private val ChatViewModel.typed get() = composerText.state.text.toString()

    @Test
    fun `the screen is given the group's wait`() =
        runViewModelTest {
            val viewModel = group()

            assertEquals(SendWait(wait.sendAllowedAt, 30), viewModel.sendWaiting.value)
        }

    @Test
    fun `typed text is not sent, stays in the field, and the wait is explained`() =
        runViewModelTest {
            val viewModel = group()
            type(viewModel, "Hi")

            viewModel.effects.test {
                send(viewModel, ChatEvent.Send())

                assertEquals(ChatEffect.SlowModeWait(30, 20), awaitItem())
                expectNoEvents()
            }
            assertTrue(messages.sent.isEmpty())
            assertEquals("Hi", viewModel.typed)
        }

    @Test
    fun `an attach preview does not send, keeps the typed text as its caption, and gives it back when closed`() =
        runViewModelTest {
            val viewModel = group()
            type(viewModel, "Hi")
            send(viewModel, ChatEvent.AttachMedia(listOf("content://a")))
            assertEquals("Hi", viewModel.attachCaption.content.text)
            assertEquals("", viewModel.typed)

            viewModel.effects.test {
                send(viewModel, ChatEvent.SendAttachments())

                assertEquals(ChatEffect.SlowModeWait(30, 20), awaitItem())
                expectNoEvents()
            }
            assertTrue(attachments.sent.isEmpty())
            assertEquals(
                1,
                viewModel.state.attachPreview
                    ?.items
                    ?.size,
            )
            assertEquals("Hi", viewModel.attachCaption.content.text)
            assertEquals("", viewModel.typed)

            send(viewModel, ChatEvent.DismissAttachments)

            assertNull(viewModel.state.attachPreview)
            assertEquals("Hi", viewModel.typed)
            assertEquals("", viewModel.attachCaption.content.text)
            assertTrue(attachments.sent.isEmpty())
        }

    @Test
    fun `no recording starts`() =
        runViewModelTest {
            val viewModel = group()

            send(viewModel, VoiceEvent.Start())

            assertEquals(emptyList<String>(), recorder.calls)
            assertNull(viewModel.voiceRecording.value)
        }

    @Test
    fun `a sticker is not sent`() =
        runViewModelTest {
            val viewModel = group()

            send(viewModel, ChatEvent.SendSticker(sticker(1)))

            assertTrue(attachments.sentStickers.isEmpty())
        }

    @Test
    fun `the save of an edit still goes`() =
        runViewModelTest {
            val viewModel = group()
            send(viewModel, ChatEvent.Edit(1))
            type(viewModel, "Changed")

            send(viewModel, ChatEvent.Send())

            assertEquals(listOf(text("Changed")), messageActions.edits)
            assertTrue(messages.sent.isEmpty())
        }

    @Test
    fun `a message scheduled for later still goes`() =
        runViewModelTest {
            val viewModel = group()
            type(viewModel, "Later")

            send(viewModel, ChatEvent.Send(SendOptions(scheduledAt = 1_800_000_000)))

            assertEquals(text("Later"), messages.sent.single().second)
        }

    @Test
    fun `typing saves the draft as usual`() =
        runViewModelTest {
            val viewModel = group()

            type(viewModel, "Hi")
            advanceTimeBy(ChatComposer.DRAFT_SAVE_DELAY_MILLIS)
            runCurrent()

            assertEquals(listOf(CLUB to text("Hi")), messages.drafts)
        }

    @Test
    fun `without slow mode, text, stickers and recordings go`() =
        runViewModelTest {
            val viewModel = group(mode = null)
            type(viewModel, "Hi")

            send(viewModel, ChatEvent.Send(), ChatEvent.SendSticker(sticker(1)), VoiceEvent.Start())

            assertNull(viewModel.sendWaiting.value)
            assertEquals(text("Hi"), messages.sent.single().second)
            assertEquals(1, attachments.sentStickers.size)
            assertTrue(recorder.calls.first().startsWith("start:"))
        }

    @Test
    fun `a keyboard button that sends its text is held, one that asks for the location is not`() =
        runViewModelTest {
            val rows =
                persistentListOf(
                    persistentListOf(KeyboardButton("Menu", BotButtonStyle.Default, KeyboardButtonType.Text)),
                    persistentListOf(
                        KeyboardButton("Here", BotButtonStyle.Default, KeyboardButtonType.RequestLocation),
                    ),
                )
            val keyboard =
                ReplyMarkup.ShowKeyboard(
                    rows = rows,
                    resize = false,
                    oneTime = false,
                    persistent = false,
                    personal = false,
                    placeholder = "",
                    forceReply = false,
                )
            val viewModel = group(markup = keyboard)

            viewModel.effects.test {
                send(viewModel, BotKeyboardEvent.Press(KEYBOARD, BotButtonPosition(0, 0)))
                assertEquals(ChatEffect.SlowModeWait(30, 20), awaitItem())
                send(viewModel, BotKeyboardEvent.Press(KEYBOARD, BotButtonPosition(1, 0)))
                assertEquals(BotKeyboardEffect.ShareLocation, awaitItem())
                expectNoEvents()
            }

            assertTrue(messages.sent.isEmpty())
        }

    private companion object {
        const val CLUB = -1_000_000_000_900L
        const val BOT = 77L
        const val KEYBOARD = 5L
    }
}
