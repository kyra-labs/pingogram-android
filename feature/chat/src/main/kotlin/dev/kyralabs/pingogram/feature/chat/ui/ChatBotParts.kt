package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.repository.BotButtonRepository
import dev.kyralabs.pingogram.core.domain.repository.InlineBotRepository
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotStartInbox
import dev.kyralabs.pingogram.feature.chat.ui.bot.ChatBotCommands
import dev.kyralabs.pingogram.feature.chat.ui.bot.MiniAppOpener
import dev.kyralabs.pingogram.feature.chat.ui.bot.SlashSources
import dev.kyralabs.pingogram.feature.chat.ui.bots.ChatBotButtons
import dev.kyralabs.pingogram.feature.chat.ui.bots.ChatBotKeyboard
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import dev.kyralabs.pingogram.feature.chat.ui.inline.ChatInlineBots
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineBotRepositories
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareInbox
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The parts of a conversation that deal with bots: their commands (typed, in their sheet, and "Start"), inline bots'
 * results above the composer, the buttons under bots' messages, the keyboard in effect, and the Mini Apps they open.
 * Each is a class of its own; this holds them, and [ChatViewModel] reads them from here.
 */
internal class ChatBotParts(
    parts: ChatPartContext,
    bots: BotRepositories,
    repositories: ConversationRepositories,
    conversation: BotConversation,
    dispatcher: CoroutineDispatcher,
    log: ChatLog,
    confirmsCommands: Flow<Boolean> = flowOf(false),
) {
    private val composer = conversation.composer

    val commands =
        ChatBotCommands(
            chatId = parts.chatId,
            sources = bots.slash,
            users = repositories.users,
            chats = repositories.chats,
            messages = repositories.messages,
            composer = composer,
            inbox = bots.starts,
            savedState = parts.savedState,
            scope = parts.scope,
            onEffect = parts.onEffect,
            log = log,
            confirmsCommands = confirmsCommands,
        )

    /** What a bot's Mini App button in this chat opens, for the reply keyboard and the inline results' button. */
    val miniApps =
        MiniAppOpener(parts.chatId, bots.slash.miniApps, repositories.chats)

    val inlineBots =
        ChatInlineBots(
            chatId = parts.chatId,
            repositories = bots.inline,
            bots = bots.inlineBots,
            composer = composer,
            scope = parts.scope,
            onEffect = parts.onEffect,
            log = log,
            miniApps = miniApps,
        )

    val buttons =
        ChatBotButtons(
            chatId = parts.chatId,
            repository = bots.buttons.repository,
            users = repositories.users,
            chats = repositories.chats,
            search = repositories.search,
            groups = repositories.groups,
            targetPreferences = bots.buttons.targetPreferences,
            composer = composer,
            shareInbox = bots.buttons.shareInbox,
            messageOf = parts.messageOf,
            canWrite = conversation.canWrite,
            scope = parts.scope,
            dispatcher = dispatcher,
            onEffect = parts.onEffect,
            miniApps = miniApps,
        )

    val keyboard =
        ChatBotKeyboard(
            chatId = parts.chatId,
            topic = conversation.topic,
            chat = conversation.chat,
            history = parts.history,
            messages = repositories.messages,
            attachments = repositories.attachments,
            repository = bots.buttons.repository,
            users = repositories.users,
            chats = repositories.chats,
            search = repositories.search,
            groups = repositories.groups,
            targetPreferences = bots.buttons.targetPreferences,
            composer = composer,
            savedState = parts.savedState,
            canWrite = conversation.canWrite,
            writable = conversation.writable,
            onOpenPoll = conversation.onOpenPoll,
            scope = parts.scope,
            dispatcher = dispatcher,
            onEffect = parts.onEffect,
            miniApps = miniApps,
        )
}

/**
 * Where [ChatBotParts] reach bots: their commands and Mini Apps, their starts, inline bots ([inlineBots] the
 * topic's in a topic), and the buttons they attach.
 */
internal class BotRepositories(
    val slash: SlashSources,
    val starts: BotStartInbox,
    val inline: InlineBotRepositories,
    val inlineBots: InlineBotRepository,
    val buttons: BotButtonSources,
)

/**
 * What the buttons under bots' messages and on their keyboards work through: the bots' answers, the shares they hand
 * to other chats, and what their sheets of chats take from the settings, locked chats among it.
 */
internal class BotButtonSources(
    val repository: BotButtonRepository,
    val shareInbox: ShareInbox,
    val targetPreferences: TargetPreferences,
)

/**
 * What [ChatBotParts] follow of the conversation: its [composer], its [topic] and [chat], whether the user can write in
 * it now ([canWrite]) and as it changes ([writable]), and how a keyboard button opens a new poll ([onOpenPoll]).
 */
internal class BotConversation(
    val composer: ChatComposer,
    val topic: MessageTopic?,
    val chat: Flow<Chat>,
    val canWrite: () -> Boolean,
    val writable: Flow<Boolean>,
    val onOpenPoll: (requiredQuiz: Boolean?) -> Unit,
)
