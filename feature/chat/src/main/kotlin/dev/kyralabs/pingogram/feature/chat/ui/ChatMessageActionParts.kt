package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.TextFindings
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedStorageRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.forward.ChatForwarding
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * The parts of a conversation that act on messages: the actions sheet and what it does, selection mode, reports,
 * saving media to the device, and forwarding. Each is a class of its own; this holds them, made in the order
 * [ChatViewModel] made them, which reads them from here.
 */
internal class ChatMessageActionParts(
    parts: ChatPartContext,
    repositories: ConversationRepositories,
    sources: MessageActionSources,
    conversation: MessageActionConversation,
    features: MessageActionFeatures,
    dispatcher: CoroutineDispatcher,
) {
    val messageActions =
        ChatMessageActions(
            chatId = parts.chatId,
            repository = sources.actions,
            composer = conversation.composer,
            scope = parts.scope,
            current = conversation.current,
            onEffect = parts.onEffect,
            onForward = { forwarding.open(it) },
            onSelect = { selection.select(it) },
            onReport = { reporting.start(it) },
            onReplyElsewhere = conversation.onReplyElsewhere,
            inThread = conversation.inThread,
            onSave = { saving.save(it) },
            onSelectionDeleted = { selection.clear() },
            translationAction = features.translationAction,
            onRetractVote = features.onRetractVote,
            onStopPoll = features.onStopPoll,
            findInText = features.findInText,
            sentAt = features.sentAt,
        )

    val selection =
        ChatSelection(
            chatId = parts.chatId,
            repository = sources.actions,
            savedState = parts.savedState,
            scope = parts.scope,
            current = conversation.current,
            onEffect = parts.onEffect,
        )

    val reporting =
        ChatReporting(
            chatId = parts.chatId,
            repository = sources.actions,
            scope = parts.scope,
            onEffect = parts.onEffect,
            onReported = { selection.clear() },
        )

    val saving =
        ChatSaving(
            files = sources.files,
            storage = sources.storage,
            savedState = parts.savedState,
            scope = parts.scope,
            onEffect = parts.onEffect,
        )

    val forwarding =
        ChatForwarding(
            fromChatId = parts.chatId,
            chats = repositories.chats,
            search = repositories.search,
            users = repositories.users,
            groups = repositories.groups,
            actions = sources.actions,
            scope = parts.scope,
            dispatcher = dispatcher,
            targetPreferences = sources.targetPreferences,
            onEffect = parts.onEffect,
        )

    /** The events of selection mode, reporting and saving. */
    val selectionEvents =
        ChatSelectionEvents(selection, reporting, saving, messageActions, forwarding, conversation.history)
}

/** Where [ChatMessageActionParts] act on messages, save media and keep the forward sheet's order. */
internal class MessageActionSources(
    val actions: MessageActionRepository,
    val files: FileRepository,
    val storage: SharedStorageRepository,
    val targetPreferences: TargetPreferences,
)

/**
 * What [ChatMessageActionParts] follow of the conversation: its [composer], the chat and history an action acts in
 * ([current], null while the chat is not known), the history now, whether it is a thread, and how a message is
 * replied to in another chat.
 */
internal class MessageActionConversation(
    val composer: ChatComposer,
    val current: suspend () -> ActionContext?,
    val history: suspend () -> ChatHistory,
    val inThread: Boolean,
    val onReplyElsewhere: (messageId: Long) -> Unit,
)

/** What the message features add to a message's actions: translation or summary, found text, poll actions, its time. */
internal class MessageActionFeatures(
    val translationAction: suspend (Message) -> List<MessageAction>,
    val findInText: suspend (Message) -> TextFindings,
    val onRetractVote: (messageId: Long) -> Unit,
    val onStopPoll: (messageId: Long) -> Unit,
    val sentAt: (Message) -> UiText,
)

/**
 * What the message actions act in, asked as they need it: the [chat] (none while it is not known), its [history], the
 * user and the users known ([users]), and whether the composer shows ([canWrite]).
 */
internal fun actionContextOf(
    chat: Flow<ChatLookup>,
    history: suspend () -> ChatHistory,
    users: UserRepository,
    canWrite: () -> Boolean,
): suspend () -> ActionContext? =
    {
        (chat.first() as? ChatLookup.Found)?.chat?.let { found ->
            ActionContext(
                chat = found,
                history = history(),
                myUserId = users.myUserId.first(),
                canWrite = canWrite(),
                users = users.users.first(),
            )
        }
    }
