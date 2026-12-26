package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.PollRepository
import dev.kyralabs.pingogram.core.domain.repository.SendAsRepository
import dev.kyralabs.pingogram.core.domain.repository.VideoNoteRepository
import dev.kyralabs.pingogram.core.domain.repository.VoiceNoteRepository
import dev.kyralabs.pingogram.core.ui.text.messagePreviewText
import dev.kyralabs.pingogram.feature.chat.ui.attach.ChatAttachments
import dev.kyralabs.pingogram.feature.chat.ui.composer.AfterLeaving
import dev.kyralabs.pingogram.feature.chat.ui.composer.CaptionHandoff
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkPreview
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerTargets
import dev.kyralabs.pingogram.feature.chat.ui.forward.ChatTargets
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import dev.kyralabs.pingogram.feature.chat.ui.reply.ChatMediaReplacement
import dev.kyralabs.pingogram.feature.chat.ui.reply.ChatReplyElsewhere
import dev.kyralabs.pingogram.feature.chat.ui.sendas.ChatSendAs
import dev.kyralabs.pingogram.feature.chat.ui.share.ChatShares
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareInbox
import dev.kyralabs.pingogram.feature.chat.ui.videonote.VideoNoteRecording
import dev.kyralabs.pingogram.feature.chat.ui.voice.ChatRecorder
import dev.kyralabs.pingogram.feature.chat.ui.voice.VoiceRecorder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/**
 * The parts of a conversation's composer: the text and its reply or edit, the messages it quotes, the attach preview
 * and its forms, voice and video messages, what other apps share in, replies in another chat, replacing an edited
 * message's media, and who the user sends as. Each is a class of its own; this holds them, made in the order
 * [ChatViewModel] made them, which reads them from here.
 */
internal class ChatComposerParts(
    parts: ChatPartContext,
    repositories: ConversationRepositories,
    sources: ComposerSources,
    conversation: ComposerConversation,
    dispatcher: CoroutineDispatcher,
    log: ChatLog,
) {
    /** The preview of the first link in the composer's text, for its strip. */
    val linkPreview =
        ComposerLinkPreview(
            parts.chatId,
            repositories.linkPreviews,
            parts.scope,
            parts.savedState,
            conversation.canAddLinkPreviews,
        )

    val composer: ChatComposer =
        ChatComposer(
            chatId = parts.chatId,
            repository = repositories.messages,
            actions = sources.actions,
            savedState = parts.savedState,
            scope = parts.scope,
            drafts = conversation.drafts,
            messageOf = { id -> parts.messageOf(id) ?: targets[id] },
            onEffect = parts.onEffect,
            log = log,
            previews = linkPreview,
            captionLengths = repositories.attachments.captionLengthMax,
        )

    /** The messages the composer replies to or edits that the history does not hold, fetched for its bar. */
    val targets = ComposerTargets(parts.chatId, repositories.messages, parts.scope, composer::onMessageGone)

    /** Whether picked photos and videos go without compression by default (Data and storage). */
    private val originalQualityByDefault =
        conversation.originalByDefault.stateIn(parts.scope, SharingStarted.Eagerly, false)

    val attachments =
        ChatAttachments(
            parts = parts,
            repository = repositories.attachments,
            composer = composer,
            afterLeaving =
                AfterLeaving(
                    parts.chatId,
                    conversation.drafts,
                    repositories.messages,
                    linkPreview.firstLink,
                    conversation.openComposer,
                    conversation.onUnsent,
                ),
            originalByDefault = { originalQualityByDefault.value },
            pollLimits = { sources.polls.limits() },
            now = conversation.now,
        )

    val recorder =
        ChatRecorder(
            chatId = parts.chatId,
            recorder = sources.recording.voice,
            repository = sources.recording.voiceNotes,
            video = sources.recording.video.recorder,
            videoNotes = sources.recording.videoNotes,
            settings = sources.recording.video.settings,
            savedState = parts.savedState,
            scope = parts.scope,
            replies = composer,
            clock = sources.recording.clock,
            onStart = conversation.onRecordStart,
            onEffect = parts.onEffect,
            log = log,
        )

    val shares =
        ChatShares(parts.chatId, sources.shareInbox, conversation.onScreen, composer, attachments, parts.scope) {
            parts.onEffect(ChatEffect.RecordVoiceNow)
        }

    /** Replying to a message in another chat, both ways ([ChatReplyElsewhere]). */
    val replyElsewhere =
        ChatReplyElsewhere(
            chatId = parts.chatId,
            targets =
                ChatTargets(
                    repositories.chats,
                    repositories.search,
                    repositories.users,
                    repositories.groups,
                    parts.scope,
                    sources.targetPreferences,
                ),
            inbox = sources.shareInbox,
            onScreen = conversation.onScreen,
            composer = composer,
            previewOf = { id ->
                parts.messageOf(id)?.let { messagePreviewText(it, repositories.users.myUserId.value) { null } }
            },
            scope = parts.scope,
            dispatcher = dispatcher,
            onEffect = parts.onEffect,
        )

    /** Replacing the media of the message being edited ([ChatMediaReplacement]). */
    val mediaReplacement =
        ChatMediaReplacement(
            chatId = parts.chatId,
            repository = repositories.attachments,
            composer = composer,
            attachments = attachments,
            scope = parts.scope,
            onEffect = parts.onEffect,
        )

    val sendAs =
        ChatSendAs(
            chatId = parts.chatId,
            chats = repositories.chats,
            users = repositories.users,
            repository = sources.sendAs,
            scope = parts.scope,
            onEffect = parts.onEffect,
        )
}

/** Where [ChatComposerParts] send, record, share and pick the sender through, beyond [ConversationRepositories]. */
internal class ComposerSources(
    val actions: MessageActionRepository,
    val recording: ComposerRecording,
    val sendAs: SendAsRepository,
    val shareInbox: ShareInbox,
    val polls: PollRepository,
    val targetPreferences: TargetPreferences,
)

/** What records voice and video messages, and where they go ([voiceNotes] and [videoNotes] the topic's in a topic). */
internal class ComposerRecording(
    val voice: VoiceRecorder,
    val voiceNotes: VoiceNoteRepository,
    val video: VideoNoteRecording,
    val videoNotes: VideoNoteRepository,
    val clock: () -> Long,
)

/**
 * What [ChatComposerParts] follow of the conversation: its [drafts], whether its screen shows ([onScreen]), whether
 * photos go without compression by default, the time in seconds ([now]), what a recording's start pauses, and where a
 * refusal ([onUnsent]) and its caption ([openComposer], null while its account does not have the chat open again) go
 * once the conversation is left.
 */
internal class ComposerConversation(
    val drafts: Flow<ChatDraft?>,
    val onScreen: StateFlow<Boolean>,
    val originalByDefault: Flow<Boolean>,
    val now: () -> Long,
    val onRecordStart: () -> Unit,
    val onUnsent: (DomainError) -> Unit = {},
    val openComposer: () -> CaptionHandoff? = { null },
    val canAddLinkPreviews: Flow<Boolean> = flowOf(true),
)
