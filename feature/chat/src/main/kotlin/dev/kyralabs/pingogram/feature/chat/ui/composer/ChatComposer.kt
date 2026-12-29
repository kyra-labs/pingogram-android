package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.AttachmentLimits
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.TextQuote
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.ui.trace.SendMessageTrace
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatLog
import dev.kyralabs.pingogram.feature.chat.ui.MessageDrafts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * What the conversation's composer does (`REQUIREMENTS.md` FR-C5, FR-C6), for `ChatViewModel`: it owns the [text] the
 * field edits and its [mode], sends the text, replies, edits messages, and keeps the chat's draft in step.
 *
 * - **Drafts**: the chat's draft ([drafts], TDLib's `Chat.draftMessage`) fills an empty field when the chat opens, with
 *   the message it replies to. A draft changed on another device replaces the text only while the field is empty and
 *   unfocused, never what the user is typing. The text and its reply go back as the draft [DRAFT_SAVE_DELAY_MILLIS]
 *   after the last change, and at once when the screen stops ([flush]); only when they differ from the chat's draft,
 *   so a voice note draft from another app stays until the user types. TDLib echoes each saved draft back; echoes are
 *   recognized by their text and reply, so a late one cannot refill a field emptied meanwhile.
 * - **Sending** ([send]) empties the field at once and sends the text, as a reply if the composer replies
 *   ([ComposerMode.Replying]), which clears the chat's draft; the message shows through the history. A refused message
 *   comes back into the field, if it is still empty, with its reply and a snackbar ([ChatEffect.ShowError]); a
 *   scheduled one is confirmed with [ChatEffect.MessageScheduled].
 * - **Replying** ([reply], [cancelReply]) changes what the next message replies to, and the draft with it: a message
 *   of the chat, the part of its text the user quoted (a quote reply), or a message of another chat ([replyElsewhere],
 *   "Reply in another chat"). A message sent from the attach menu takes the reply along ([takeReply]) and gives it
 *   back if it is refused ([restoreReply]).
 * - **Captions** ([CaptionHandoff]): while the attach preview is open, the text is lent to it ([lendText]) as its
 *   [caption], unless it is too long for one ([captionLengths]): it then stays in the field. The composer's text is
 *   what the two hold together ([composed]), which is what the draft follows and what comes back ([returnText]). A
 *   caption being sent stays the draft until Telegram took the message ([takeCaption], [onCaptionSent]); TDLib clears
 *   the draft only for a text message. A [refused] one goes below what was written meanwhile ([place]).
 * - **Editing** ([edit]) saves the draft as it is, keeps the composer's text and reply aside ([ComposerStash]), and
 *   fills the field with the message's text or caption. Drafts are left alone meanwhile. [send] then leaves the edit
 *   at once, giving the composer back what it held, and sends the edit ([MessageActionRepository.editText] or
 *   `editCaption`, from [messageOf]'s message); nothing when the text did not change. A refused edit comes back, if
 *   the composer is still as the edit left it, with a snackbar. [cancelEdit] gives the composer back without editing.
 *   Replacing the edited message's media ([takeMediaEdit]) leaves the edit the same way, with its text as the new
 *   media's caption, and [restoreMediaEdit] brings it back when Telegram refuses the new media.
 * - **Link previews** ([previews]): what a draft or an edited message says about its link preview (removed, above the
 *   text, its size) goes back with the draft, the message sent from it and the edit, so a choice made on any device
 *   is kept. The strip's close button removes the preview ([removeLinkPreview]), which an edit saves even when its
 *   text did not change.
 * - **Shared text** ([addShared], direct share) joins the field once the chat's draft is known, for the user to send.
 * - **Process death**: the text, its formatting and the mode are kept in [savedState] on every change.
 *
 * Runs in [scope], the view model's, on the main thread like the text field, following the text and the drafts from
 * [start] on.
 */
@Suppress(
    "LongParameterList", // The chat, where it sends to and keeps state, what it follows, looks up and tells.
    "TooManyFunctions", // An entry point per thing the composer does (reply, edit, send), and the draft they share.
)
internal class ChatComposer(
    private val chatId: Long,
    private val repository: MessageRepository,
    private val actions: MessageActionRepository,
    private val savedState: SavedStateHandle,
    private val scope: CoroutineScope,
    private val drafts: Flow<ChatDraft?>,
    private val messageOf: (Long) -> Message?,
    private val onEffect: (ChatEffect) -> Unit,
    private val log: ChatLog,
    private val previews: ComposerLinkPreview,
    private val captionLengths: Flow<Int> = flowOf(AttachmentLimits.CAPTION_LENGTH_MAX_DEFAULT),
) : CaptionHandoff,
    MessageDrafts {
    /** The text the composer edits. */
    val text = ComposerText(restoredText(savedState[KEY_TEXT], savedState[KEY_ENTITIES]) ?: FormattedText.Empty)

    override val caption =
        ComposerText(restoredText(savedState[KEY_CAPTION], savedState[KEY_CAPTION_ENTITIES]) ?: FormattedText.Empty)
            .apply { lengthMax = AttachmentLimits.CAPTION_LENGTH_MAX_DEFAULT }

    /** Whether the text is lent to the attach preview, whose [caption] is part of it then ([composed]). */
    private var isLent: Boolean
        get() = lent.value
        set(value) {
            lent.value = value
            savedState[KEY_LENT] = value
        }
    private val lent = mutableStateOf(savedState[KEY_LENT] ?: false)

    /** The composer's text, wherever it is: what the field holds, then the [caption] while it is lent. */
    private val composed: FormattedText
        get() = if (isLent) text.content.joinedBy(caption.content) else text.content

    /** [composed] with the captions about to join it ([refused]), as the draft keeps it. */
    private val kept: FormattedText
        get() = refused.below(composed)

    /** The captions Telegram refused, until each has its place ([place]). */
    private val refused = RefusedCaptions(savedState)

    /** The last caption taken to be sent, until Telegram took or refused it: the chat's draft meanwhile. */
    private var sending: SentCaption? = null

    private val mutableMode = MutableStateFlow(savedState.restoredMode())

    /** Whether the composer writes a new message, replies or edits; then every change. */
    val mode: StateFlow<ComposerMode> = mutableMode.asStateFlow()

    /** Whether the field has the focus ([setFocused]), which keeps drafts from other devices out of it. */
    private var isFocused = false

    /** The chat's draft as TDLib last reported it, or as last saved; null until TDLib reported it. */
    private var chatDraft: ComposerDraft? = null

    /** The draft that last filled the empty field: whatever became of its text since, the user had it. */
    private var filledWith: ComposerDraft? = null

    /** The drafts saved and not echoed back yet, oldest first, by [echoKey]. */
    private val echoes = ArrayDeque<EchoKey>()

    private var pendingSave: Job? = null

    /** Counts the drafts saved, so that one still looking at its text's links gives way to a later one. */
    private var saves = 0

    /** Completed once TDLib reported the chat's draft, which fills an empty field first ([addShared]). */
    private val draftReported = CompletableDeferred<Unit>()

    /** Starts following the text and the caption (for [savedState] and the draft) and the chat's drafts, once. */
    fun start() {
        scope.launch {
            snapshotFlow { text.content }.collect { content ->
                savedState[KEY_TEXT] = content.text
                savedState[KEY_ENTITIES] = content.savedEntities()
                scheduleSave()
            }
        }
        scope.launch {
            snapshotFlow { caption.content }.collect { content ->
                savedState[KEY_CAPTION] = content.text
                savedState[KEY_CAPTION_ENTITIES] = content.savedEntities()
                if (isLent) scheduleSave()
            }
        }
        scope.launch { drafts.collect(::onChatDraft) }
        scope.launch { captionLengths.collect { caption.lengthMax = it } }
        refused.waiting.forEach { scope.launch { place(it) } }
        // Behind the attach preview the empty field says nothing about the text's link preview.
        previews.isAway = isLent && text.isEmpty
        previews.follow(text)
    }

    /** The link preview strip's close button: the text goes without its preview, and the draft says so. */
    fun removeLinkPreview() {
        previews.remove()
        scheduleSave()
    }

    /** The field gained or lost the focus. */
    fun setFocused(focused: Boolean) {
        isFocused = focused
    }

    /**
     * The next message replies to message [messageId] of the chat, quoting [quote] of its text if not null; an edit in
     * progress is cancelled first.
     */
    override fun reply(
        messageId: Long,
        quote: TextQuote?,
    ) = replyAs(ReplyTarget(messageId, quote))

    /**
     * The next message replies to [target], a message of another chat handed over by its conversation ("Reply in
     * another chat"); an edit in progress is cancelled first.
     */
    fun replyElsewhere(target: ReplyTarget) = replyAs(target)

    private fun replyAs(target: ReplyTarget) {
        cancelEdit()
        setMode(ComposerMode.Replying(target))
        scheduleSave()
    }

    /**
     * The message the next message replies to, for a message sent from the attach menu, which takes the reply along:
     * the reply ends, as sending a text ends it, and the draft follows. Null when the composer replies to nothing.
     */
    override fun takeReply(): ReplyTarget? {
        val replying = mode.value as? ComposerMode.Replying ?: return null
        setMode(ComposerMode.Writing)
        scheduleSave()
        return replying.target
    }

    /** Replies as [target] again after what [takeReply] gave it to was refused, unless a reply or edit began. */
    override fun restoreReply(target: ReplyTarget) {
        if (mode.value != ComposerMode.Writing) return
        setMode(ComposerMode.Replying(target))
        scheduleSave()
    }

    /** The next message replies to nothing. */
    fun cancelReply() {
        if (mode.value !is ComposerMode.Replying) return
        setMode(ComposerMode.Writing)
        scheduleSave()
    }

    /**
     * Edits [message]: saves the draft now if it changed, keeps the composer's text and reply aside (those of the edit
     * it replaces, if one is in progress), and fills the field with the message's text or caption. Its media can be
     * replaced from [replace]'s picker, if not null.
     */
    override fun edit(
        message: Message,
        replace: ReplaceMedia?,
    ) {
        val stash =
            when (val current = mode.value) {
                is ComposerMode.Editing -> {
                    current.stash
                }

                else -> {
                    pendingSave?.cancel()
                    // Undispatched: the draft is read before the field changes below.
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { saveDraft() }
                    ComposerStash(text.content, current.replyTo)
                }
            }
        setMode(ComposerMode.Editing(message.id, stash, replace))
        previews.adopt(message.linkPreviewOptions, message.linkPreview, message.editTarget != EditTarget.Text)
        text.setContent(message.editableText)
    }

    /** Leaves the edit in progress without sending it, giving the composer back what it held; nothing otherwise. */
    fun cancelEdit() {
        val editing = mode.value as? ComposerMode.Editing ?: return
        restore(editing.stash)
    }

    /** Message [messageId] is gone (deleted): a reply to it, or its edit, ends. */
    fun onMessageGone(messageId: Long) {
        if (mode.value.messageId != messageId) return
        if (mode.value is ComposerMode.Editing) cancelEdit() else cancelReply()
    }

    /**
     * Sends the text as [options] say, if there is more than white space, or the edit in progress. Empties the field
     * before the request is sent, so the next message can be typed at once.
     */
    fun send(options: SendOptions) {
        when (val current = mode.value) {
            is ComposerMode.Editing -> saveEdit(current)
            else -> sendMessage(options, current.replyTo)
        }
    }

    override fun lendText() {
        if (mode.value is ComposerMode.Editing) return
        flush()
        isLent = true
        val content = text.content
        if (content.text.excess(caption.lengthMax ?: Int.MAX_VALUE) > 0) return
        caption.setContent(content)
        previews.isAway = true
        text.setContent(FormattedText.Empty)
    }

    override fun returnText() {
        val returned = composed
        endLending(returned)
        if (returned != text.content) text.setContent(returned)
    }

    override fun takeCaption(): SentCaption {
        val sent = onItsWay(caption.content, text.content)
        endLending(FormattedText.Empty)
        return sent
    }

    /** The [caption] is the preview's no longer: [returned] is back in the field, or blank when nothing is. */
    private fun endLending(returned: FormattedText) {
        if (previews.isAway && returned.text.isBlank()) previews.adopt(options = null)
        previews.isAway = false
        isLent = false
        caption.setContent(FormattedText.Empty)
    }

    override fun takeText(): SentCaption? {
        val content = text.content
        if (mode.value is ComposerMode.Editing || content.text.isBlank()) return null
        val sent = onItsWay(content, FormattedText.Empty)
        text.setContent(FormattedText.Empty)
        return sent
    }

    /** [content] on its way as a caption, [beside] left in the field: both are saved as the draft first. */
    private fun onItsWay(
        content: FormattedText,
        beside: FormattedText,
    ): SentCaption {
        flush()
        val draft = ComposerDraft(composed, mode.value.replyTo, previews.current()?.forText(composed.text))
        return SentCaption(content, beside, draft).also { sending = it }
    }

    override fun onCaptionSent(sent: SentCaption) {
        if (sending === sent) sending = null
        val editing = mode.value as? ComposerMode.Editing
        when {
            editing == null -> flush()

            // The edit gives back what the composer held, or else the chat's draft, which must not be the caption.
            chatDraft?.echoKey == sent.draft.echoKey -> scope.launch { saveDraft(editing.stash) { null } }
        }
    }

    override fun restoreCaption(sent: SentCaption): CaptionPlace? {
        if (sending === sent) sending = null
        if (sent.content.text.isBlank()) return null
        val isAlone = kept.text.isBlank()
        refused.add(sent)
        scope.launch { place(sent) }
        scheduleSave()
        return when {
            mode.value is ComposerMode.Editing -> CaptionPlace.BehindEdit
            isAlone -> null
            else -> CaptionPlace.BelowText
        }
    }

    override fun adoptCaption(
        sent: SentCaption,
        replyTo: ReplyTarget?,
    ) {
        scope.launch {
            draftReported.await()
            if (sent.isKeptBy(filledWith)) return@launch
            restoreCaption(sent)
            replyTo?.let(::restoreReply)
        }
    }

    override fun releaseCaption(sent: SentCaption) {
        scope.launch {
            draftReported.await()
            val filled = filledWith?.takeIf { sent.beside.text.isBlank() && sent.isKeptBy(it) } ?: return@launch
            if (isLent || mode.value is ComposerMode.Editing || text.content != filled.text) return@launch
            filledWith = null
            if (mode.value.replyTo == filled.replyTo) setMode(ComposerMode.Writing)
            previews.adopt(options = null)
            text.setContent(FormattedText.Empty)
            scheduleSave()
        }
    }

    /**
     * Adds the refused [caption] below the composer's text, or the text an edit keeps aside, one at a time. The text's
     * own link preview choice stays, unless the caption has its first link. In the field it waits for the end of the
     * word the keyboard is composing, which any change from code would end, and for the text lent to come back.
     */
    private suspend fun place(caption: SentCaption) =
        refused.inTurn {
            var before: ComposerStash
            var isFirstLink: Boolean
            do {
                snapshotFlow { hasPlace }.first { it }
                before = held
                isFirstLink = previews.firstLink(before.text) == null
            } while (!hasPlace || held != before)
            refused.remove(caption)
            val editing = mode.value as? ComposerMode.Editing
            if (editing == null) {
                if (isFirstLink) previews.adopt(caption.draft.linkPreview)
                text.append(caption.content)
            } else {
                val options = if (isFirstLink) caption.draft.linkPreview else chatDraft?.linkPreview
                placeBehind(editing, before, caption, options)
            }
        }

    /** Adds [caption] to what [editing] gives back ([held]), unless that is the draft, still the caption by itself. */
    private suspend fun placeBehind(
        editing: ComposerMode.Editing,
        held: ComposerStash,
        caption: SentCaption,
        options: LinkPreviewOptions?,
    ) {
        if (editing.stash.isEmpty && caption.isKeptBy(chatDraft)) return
        val stash = ComposerStash(held.text.joinedBy(caption.content), held.replyTo ?: caption.draft.replyTo)
        setMode(editing.copy(stash = stash))
        saveDraft(stash) { options }
    }

    /** Whether a refused caption can have its place now ([place]). */
    private val hasPlace: Boolean
        get() = mode.value is ComposerMode.Editing || (!isLent && text.state.composition == null)

    /** What the composer holds, or held before the edit in progress. */
    private val held: ComposerStash
        get() =
            when (val current = mode.value) {
                is ComposerMode.Editing -> current.stash.orDraft()
                else -> ComposerStash(text.content, current.replyTo)
            }

    /** An empty stash stands for the chat's draft, unless that is a caption on its way. */
    private fun ComposerStash.orDraft(): ComposerStash {
        val draft = chatDraft?.takeIf { isEmpty && sending?.isKeptBy(it) != true }
        return draft?.let { ComposerStash(it.text, it.replyTo) } ?: this
    }

    /**
     * Saves the draft now, if it changed: the screen stops or leaves. Undispatched, so the request is sent before this
     * returns, as the view model's scope may be cancelled right after.
     */
    fun flush() {
        pendingSave?.cancel()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { saveDraft() }
    }

    private fun sendMessage(
        options: SendOptions,
        replyTo: ReplyTarget?,
    ) {
        val content = text.content
        if (content.text.isBlank()) return
        val chosen = previews.optionsFor(content)
        // A scheduled message shows no bubble in the conversation.
        if (options.scheduledAt == null) SendMessageTrace.begin()
        pendingSave?.cancel()
        // Sending clears the chat's draft, and TDLib reports that too, if there was one.
        if (chatDraft?.isEmpty == false) remember(ComposerDraft.Empty)
        chatDraft = ComposerDraft.Empty
        setMode(ComposerMode.Writing)
        text.setContent(FormattedText.Empty)
        scope.launch {
            val preview = chosen()
            when (val result = repository.sendText(chatId, content, options, replyTo, preview)) {
                is Outcome.Success -> {
                    options.scheduledAt?.let { onEffect(ChatEffect.MessageScheduled(it)) }
                }

                is Outcome.Failure -> {
                    if (text.isEmpty && mode.value == ComposerMode.Writing) {
                        chatDraft = chatDraft?.copy(linkPreview = preview)
                        previews.adopt(preview)
                        text.setContent(content)
                        replyTo?.let { setMode(ComposerMode.Replying(it)) }
                    }
                    onEffect(ChatEffect.ShowError(result.error))
                }
            }
        }
    }

    /**
     * Sends the edit of [editing]'s message: a text message needs more than white space. Leaves the edit first; an
     * unchanged text sends nothing, unless its link preview was removed. A failure brings the edit back while the
     * composer holds what the edit gave back.
     */
    private fun saveEdit(editing: ComposerMode.Editing) {
        val content = text.content
        val message = messageOf(editing.messageId)
        val target = message?.editTarget
        if (message == null || target == null) {
            onEffect(ChatEffect.ShowError(DomainError.NotFound))
        } else if (target != EditTarget.Text || content.text.isNotBlank()) {
            // From the message itself: after process death the edit is back, but not what it was filled with.
            // A removal names its link, so it holds for a link the edit put first, and for no other.
            val own = message.linkPreviewOptions.removed(previews.isRemoved)
            val preview =
                (
                    previews.removedLink?.let {
                        own?.copy(
                            url = it,
                        )
                    } ?: own
                ).takeIf { target == EditTarget.Text }
            val restored = restore(editing.stash)
            val removed = preview?.isDisabled == true && message.linkPreviewOptions?.isDisabled != true
            if (content != message.editableText || removed) sendEdit(editing, message, content, preview, restored)
        }
    }

    /**
     * Sends [content] as the edit of [editing]'s [message], with its link preview's options as the edit left them
     * ([preview]); a failure brings the edit back if [restored] still shows.
     */
    private fun sendEdit(
        editing: ComposerMode.Editing,
        message: Message,
        content: FormattedText,
        preview: LinkPreviewOptions?,
        restored: Restored,
    ) {
        scope.launch {
            val caption = message.editTarget as? EditTarget.Caption
            val result =
                if (caption == null) {
                    actions.editText(chatId, message.id, content, preview)
                } else {
                    actions.editCaption(chatId, message.id, content, caption.showAboveMedia)
                }
            result.onFailure { error ->
                if (mode.value == restored.mode && text.content == restored.text) {
                    setMode(editing)
                    previews.adopt(preview, isCaption = caption != null)
                    text.setContent(content)
                }
                onEffect(ChatEffect.ShowError(error))
            }
        }
    }

    /**
     * Leaves the edit in progress for the replacement of its message's media, as saving it does: the composer gets back
     * what it held, and the edit's text is the new media's caption. Null while not editing a message whose media can be
     * replaced, or when that message is gone.
     */
    fun takeMediaEdit(): MediaEdit? {
        val (editing, message) =
            (mode.value as? ComposerMode.Editing)
                ?.takeIf { it.replace != null }
                ?.let { editing -> messageOf(editing.messageId)?.let { editing to it } } ?: return null
        val caption = text.content
        val restored = restore(editing.stash)
        val showAbove = (message.editTarget as? EditTarget.Caption)?.showAboveMedia == true
        return MediaEdit(editing, caption, showAbove, restored.mode, restored.text)
    }

    /** Brings back [edit] after Telegram refused its new media, if the composer still holds what it gave back. */
    fun restoreMediaEdit(edit: MediaEdit) {
        if (mode.value != edit.restoredMode || text.content != edit.restoredText) return
        setMode(edit.editing)
        text.setContent(edit.caption)
    }

    /**
     * Gives the composer back [stash]: its text and reply. An empty stash takes the chat's draft instead, which may
     * have changed on another device meanwhile and would otherwise be removed.
     */
    private fun restore(stash: ComposerStash): Restored {
        val restored = stash.orDraft()
        val mode = restored.replyTo?.let { ComposerMode.Replying(it) } ?: ComposerMode.Writing
        setMode(mode)
        previews.adopt(chatDraft?.linkPreview)
        text.setContent(restored.text)
        return Restored(mode, restored.text)
    }

    private fun setMode(mode: ComposerMode) {
        mutableMode.value = mode
        savedState.saveMode(mode)
    }

    private fun scheduleSave() {
        pendingSave?.cancel()
        pendingSave =
            scope.launch {
                delay(DRAFT_SAVE_DELAY_MILLIS)
                saveDraft()
            }
    }

    private suspend fun saveDraft() {
        val current = mode.value
        val content = kept
        // An edit is not a draft: the draft stays as it was before the edit. A caption on its way stays the draft too,
        // with what the field held beside it, until something new is written.
        val isOnItsWay = content == sending?.beside && current.replyTo == null
        if (current is ComposerMode.Editing || isOnItsWay) return
        val text = composed
        val own = previews.optionsFor(text)
        saveDraft(ComposerStash(content, current.replyTo)) { refused.optionsBelow(text, own(), previews.firstLink) }
    }

    private suspend fun saveDraft(
        held: ComposerStash,
        preview: suspend () -> LinkPreviewOptions?,
    ) {
        // Before TDLib reported the chat's draft, saving could overwrite one not shown yet.
        if (chatDraft == null) return
        val save = ++saves
        val draft = ComposerDraft(held.text, held.replyTo, preview())
        if (save != saves || draft == chatDraft) return
        chatDraft = draft
        remember(draft)
        repository.setDraft(chatId, draft.text, draft.replyTo, draft.linkPreview).onFailure { error ->
            log.warn("setChatDraftMessage failed: ${error::class.simpleName}")
        }
    }

    private fun onChatDraft(draft: ChatDraft?) {
        val reported = draft.toComposerDraft()
        val echo = echoes.indexOf(reported.echoKey)
        if (echo >= 0) {
            // TDLib reports the drafts in the order they were saved, and may skip one that changed nothing. Until the
            // last one is back, the chat's draft is the last one saved.
            repeat(echo + 1) { echoes.removeFirst() }
            if (echoes.isEmpty()) chatDraft = reported
            return
        }
        chatDraft = reported
        // Not a second time while it is the preview's caption, on its way, or about to come back.
        val isCaption = isLent || refused.waiting.isNotEmpty() || reported.echoKey == sending?.draft?.echoKey
        val fills =
            !isFocused && !isCaption && text.isEmpty && mode.value == ComposerMode.Writing && !reported.isEmpty
        if (fills) {
            filledWith = reported
            reported.replyTo?.let { setMode(ComposerMode.Replying(it)) }
            previews.adopt(reported.linkPreview)
            text.setContent(reported.text)
        } else if (!draftReported.isCompleted && reported.text == kept) {
            // The text came back after process death, in the field or as the caption, and this draft is it: its
            // options are the text's.
            previews.keep(reported.linkPreview)
        }
        draftReported.complete(Unit)
    }

    /**
     * Puts [shared], a text shared into the chat (`REQUIREMENTS.md` FR-N2, direct share), into the field for the user
     * to send, after what the field holds on a line of its own, once the chat's draft is known (so a draft still to
     * fill the field is kept); an edit in progress ends first. Like typed text, it becomes the chat's draft.
     */
    fun addShared(shared: FormattedText) {
        if (shared.text.isBlank()) return
        scope.launch {
            draftReported.await()
            cancelEdit()
            val current = text.content
            text.setContent(if (current.text.isBlank()) shared else current.followedBy(shared))
        }
    }

    private fun remember(draft: ComposerDraft) {
        echoes.addLast(draft.echoKey)
        if (echoes.size > MAX_ECHOES) echoes.removeFirst()
    }

    /** What [restore] gave the composer back. */
    private class Restored(
        val mode: ComposerMode,
        val text: FormattedText,
    )

    companion object {
        /** How long after the last edit the text is saved as the chat's draft. */
        const val DRAFT_SAVE_DELAY_MILLIS = 1_000L

        /** The composer's text, for process death. */
        const val KEY_TEXT = "chat.composerText"

        /** The composer's formatting ([savedEntities]), for process death. */
        const val KEY_ENTITIES = "chat.composerEntities"

        /** The attach preview's caption and its formatting ([savedEntities]), for process death. */
        const val KEY_CAPTION = "chat.attachCaption"
        const val KEY_CAPTION_ENTITIES = "chat.attachCaptionEntities"

        /** Whether the text is lent to the attach preview, for process death. */
        const val KEY_LENT = "chat.composerTextLent"

        /** Saved drafts waiting for their echo, at most; older ones are forgotten (TDLib skipped them). */
        private const val MAX_ECHOES = 8
    }
}
