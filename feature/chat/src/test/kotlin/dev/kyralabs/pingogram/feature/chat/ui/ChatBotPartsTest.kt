package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.usecase.DefaultCheckMiniApp
import dev.kyralabs.pingogram.core.domain.model.BotButtonStyle
import dev.kyralabs.pingogram.core.domain.model.CallbackAnswer
import dev.kyralabs.pingogram.core.domain.model.CallbackData
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.InlineKeyboardButton
import dev.kyralabs.pingogram.core.domain.model.InlineKeyboardButtonType
import dev.kyralabs.pingogram.core.domain.model.KeyboardButton
import dev.kyralabs.pingogram.core.domain.model.KeyboardButtonType
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.ReplyMarkup
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.bot.SlashSources
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonPosition
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkPreview
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineBotRepositories
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [ChatBotParts] on the harness's fakes: the bots' parts made over the shared [ChatPartContext] and composer. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatBotPartsTest : ChatViewModelHarness() {
    private val effects = mutableListOf<ChatEffect>()

    private fun TestScope.botParts(
        loaded: Message? = null,
        confirmsCommands: Flow<Boolean> = flowOf(false),
        history: MutableSharedFlow<ChatHistory> = MutableSharedFlow(replay = 1),
        chat: Flow<Chat> = emptyFlow(),
        onOpenPoll: (requiredQuiz: Boolean?) -> Unit = {},
    ): ChatBotParts {
        val composer =
            ChatComposer(
                chatId = PRIVATE_CHAT,
                repository = messages,
                actions = messageActions,
                savedState = savedState,
                scope = backgroundScope,
                drafts = emptyFlow(),
                messageOf = { null },
                onEffect = { effects += it },
                log = { logged += it },
                previews = ComposerLinkPreview(PRIVATE_CHAT, null, backgroundScope, savedState, flowOf(true)),
            )
        return ChatBotParts(
            parts =
                ChatPartContext(
                    chatId = PRIVATE_CHAT,
                    savedState = savedState,
                    scope = backgroundScope,
                    onEffect = { effects += it },
                    history = history,
                    messageOf = { id -> loaded?.takeIf { it.id == id } },
                ),
            bots =
                BotRepositories(
                    slash = SlashSources(bots, snippets, DefaultCheckMiniApp(miniAppSettings, webView) { users }),
                    starts = botStarts,
                    inline = InlineBotRepositories(inlineBots, deviceLocation, locationConsent, botStarts),
                    inlineBots = inlineBots,
                    buttons = BotButtonSources(botButtons, shareInbox, TargetPreferences()),
                ),
            repositories = ConversationRepositories(users, chats, search, groups, messages, attachments),
            conversation =
                BotConversation(
                    composer = composer,
                    topic = null,
                    chat = chat,
                    canWrite = { true },
                    writable = flowOf(true),
                    onOpenPoll = onOpenPoll,
                ),
            dispatcher = StandardTestDispatcher(testScheduler),
            log = { logged += it },
            confirmsCommands = confirmsCommands,
        ).also { runCurrent() }
    }

    @Test
    fun `a command goes out to the conversation's chat`() =
        runTest {
            val commands = botParts().commands

            commands.onEvent(BotEvent.SendCommand("/help"))
            runCurrent()

            val help = FormattedText("/help", persistentListOf())
            assertEquals(listOf(Triple(PRIVATE_CHAT, help, SendOptions())), messages.sent)
        }

    @Test
    fun `a command waiting for its question is kept in the conversation's saved state`() =
        runTest {
            botParts(confirmsCommands = flowOf(true)).commands.onEvent(BotEvent.SendCommand("/help"))

            assertEquals("/help", botParts(confirmsCommands = flowOf(true)).commands.commandToConfirm.value)
            assertTrue(messages.sent.isEmpty())
        }

    @Test
    fun `a button reads its message through the shared lookup, and its effect goes where the conversation's go`() =
        runTest {
            val button = InlineKeyboardButton("Vote", BotButtonStyle.Default, InlineKeyboardButtonType.Callback(DATA))
            val keyboard = ReplyMarkup.InlineKeyboard(persistentListOf(persistentListOf(button)))
            val withButton = message(MESSAGE, PRIVATE_CHAT).copy(replyMarkup = keyboard)
            botButtons.onAnswer = { Outcome.Success(CallbackAnswer.Answered("Voted!", showAlert = true, url = URL)) }
            val buttons = botParts(loaded = withButton).buttons

            buttons.onEvent(BotButtonEvent.Press(MESSAGE, BotButtonPosition(0, 0)))
            runCurrent()

            assertEquals(listOf(ChatEffect.OpenUrl(URL)), effects)
        }

    @Test
    fun `the keyboard follows the conversation's chat and history, and its poll button opens the poll form`() =
        runTest {
            val quiz = KeyboardButton("Quiz", BotButtonStyle.Default, KeyboardButtonType.RequestPoll(quiz = true))
            val markup =
                ReplyMarkup.ShowKeyboard(
                    rows = persistentListOf(persistentListOf(quiz)),
                    resize = false,
                    oneTime = false,
                    persistent = false,
                    personal = false,
                    placeholder = "",
                    forceReply = false,
                )
            val shown = MutableSharedFlow<ChatHistory>(replay = 1)
            shown.tryEmit(history(message(MESSAGE, PRIVATE_CHAT).copy(replyMarkup = markup)))
            val opened = mutableListOf<Boolean?>()
            val keyboard =
                botParts(
                    history = shown,
                    chat = flowOf(chat().copy(replyMarkupMessageId = MESSAGE)),
                    onOpenPoll = { opened += it },
                ).keyboard
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { keyboard.state.collect {} }
            runCurrent()

            keyboard.onEvent(BotKeyboardEvent.Press(MESSAGE, BotButtonPosition(0, 0)))
            runCurrent()

            assertEquals(listOf<Boolean?>(true), opened)
            assertTrue(effects.isEmpty())
        }

    private companion object {
        const val MESSAGE = 7L
        const val URL = "https://t.me/pollbot"
        val DATA = CallbackData(byteArrayOf(1, 2, 3))
    }
}
