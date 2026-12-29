package dev.kyralabs.pingogram.feature.chat.ui.composer

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.attach.ReplyHandoff
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.take

/**
 * How the composer's text goes along with what the attach menu sends, as its caption (`REQUIREMENTS.md` FR-C5):
 * [ChatComposer]. It stays the chat's draft until Telegram took the message ([onCaptionSent]), so it is never lost.
 */
internal interface CaptionHandoff : ReplyHandoff {
    /** The attach preview's caption. */
    val caption: ComposerText

    /** The attach preview opened from the composer: its text becomes the [caption], unless it is too long for one. */
    fun lendText()

    /**
     * The attach preview closed without sending: the [caption], as it is by then, is the composer's text again. One
     * that the composer lent nothing to (files shared from another app) goes with the preview.
     */
    fun returnText()

    /** Takes the [caption] to send it with the preview, before the reply is taken. */
    fun takeCaption(): SentCaption

    /** Takes the field's text to send it as a GIF's caption; null while editing or when it is only white space. */
    fun takeText(): SentCaption?

    /** Telegram took the message with [sent], which is the chat's draft no longer. */
    fun onCaptionSent(sent: SentCaption)

    /** Telegram refused the message with [sent], which returns to the composer: where, or null for alone there. */
    fun restoreCaption(sent: SentCaption): CaptionPlace?

    /**
     * Telegram refused the message with [sent], a reply to [replyTo], after the conversation that sent it was left
     * and the chat opened again with this composer: both come here, unless the draft that kept them already did.
     */
    fun adoptCaption(
        sent: SentCaption,
        replyTo: ReplyTarget?,
    )

    /**
     * Telegram took the message with [sent] after the conversation that sent it was left and the chat opened again
     * with this composer: a field that still holds exactly the caption, as its draft filled it, is empty again, and
     * the message's reply ends.
     */
    fun releaseCaption(sent: SentCaption)
}

/**
 * A caption on its way: its text ([content]), what the field held [beside] it, and the draft that keeps both
 * until Telegram took the message ([draft]).
 */
internal class SentCaption(
    val content: FormattedText,
    val beside: FormattedText,
    val draft: ComposerDraft,
) {
    /** Whether [other] still is the draft that keeps this caption; TDLib may trim it, or drop its reply. */
    fun isKeptBy(other: ComposerDraft?): Boolean = other?.text?.text?.trim() == draft.text.text.trim()
}

/**
 * What comes of a message sent from the attach menu once its conversation was left, its composer gone with it: a
 * refused caption goes to the composer of the chat where its account has that open again ([openComposer]), or else into
 * the chat's draft in [drafts]; one sent leaves both. A topic has neither. [firstLink] finds a text's first link, and
 * [onError] says what Telegram refused.
 */
internal class AfterLeaving(
    private val chatId: Long,
    private val drafts: Flow<ChatDraft?>,
    private val messages: MessageRepository,
    private val firstLink: suspend (FormattedText) -> String?,
    private val openComposer: () -> CaptionHandoff?,
    private val onError: (DomainError) -> Unit,
) {
    /** Telegram took the message with [sent]: its draft goes, but for what the field held beside the caption. */
    suspend fun onSent(sent: SentCaption) {
        openComposer()?.releaseCaption(sent)
        val draft = drafts.firstOrNull().toComposerDraft()
        if (draft.isEmpty || draft.echoKey != sent.draft.echoKey) return
        messages.setDraft(chatId, sent.beside, replyTo = null, draft.linkPreview?.forText(sent.beside.text))
    }

    /** Telegram refused the message, which replied to [replyTo]: [sent] is in the chat's draft, below a newer text. */
    suspend fun onRefused(
        error: DomainError,
        sent: SentCaption?,
        replyTo: ReplyTarget?,
    ) {
        onError(error)
        if (sent == null || sent.content.text.isBlank()) return
        // An open composer saves its own text as the draft, over anything written there.
        openComposer()?.let { return it.adoptCaption(sent, replyTo) }
        // Not where the draft is a recording of another app.
        drafts.take(1).filter { it == null || it.content is DraftContent.Text }.collect {
            val draft = it.toComposerDraft()
            if (sent.isKeptBy(draft)) return@collect
            val options = if (firstLink(draft.text) == null) sent.draft.linkPreview else draft.linkPreview
            messages.setDraft(chatId, draft.text.joinedBy(sent.content), draft.replyTo ?: replyTo, options)
        }
    }
}

/** This text and [next] after it, on a line of its own; [next] alone where this is only white space. */
internal fun FormattedText.joinedBy(next: FormattedText): FormattedText =
    when {
        next.text.isEmpty() -> this
        text.isBlank() -> next
        else -> followedBy(next)
    }

/** A draft as the composer compares it: the text with its formatting, its reply and its link preview's options. */
internal data class ComposerDraft(
    val text: FormattedText,
    val replyTo: ReplyTarget?,
    val linkPreview: LinkPreviewOptions? = null,
) {
    val isEmpty: Boolean get() = text.text.isEmpty() && replyTo == null

    /**
     * How its echo is recognized: the trimmed text (TDLib may trim a draft) and the replied message, not the
     * quote, which TDLib may give back in another form.
     */
    val echoKey: EchoKey get() = EchoKey(text.text.trim(), replyTo?.messageId, replyTo?.chatId)

    companion object {
        val Empty = ComposerDraft(FormattedText.Empty, replyTo = null)
    }
}

/** The chat's draft as the composer compares it; empty for none, or for a recording another app left there. */
internal fun ChatDraft?.toComposerDraft(): ComposerDraft {
    val content = this?.content as? DraftContent.Text
    return ComposerDraft(content?.text ?: FormattedText.Empty, this?.replyTo, content?.linkPreviewOptions)
}

/** What recognizes a draft's echo ([ComposerDraft.echoKey]). */
internal data class EchoKey(
    val text: String,
    val replyToMessageId: Long?,
    val replyChatId: Long?,
)
