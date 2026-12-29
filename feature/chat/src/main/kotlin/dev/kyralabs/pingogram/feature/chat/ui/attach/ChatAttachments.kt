package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.PollLimits
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.ui.trace.PhotoEditorTrace
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatPartContext
import dev.kyralabs.pingogram.feature.chat.ui.SavedInBackground
import dev.kyralabs.pingogram.feature.chat.ui.composer.AfterLeaving
import dev.kyralabs.pingogram.feature.chat.ui.composer.CaptionHandoff
import dev.kyralabs.pingogram.feature.chat.ui.composer.ContentGrant
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute
import dev.kyralabs.pingogram.feature.chat.ui.composer.SentCaption
import dev.kyralabs.pingogram.feature.chat.ui.composer.followedBy
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What the composer's attach menu does (`REQUIREMENTS.md` FR-C5), for `ChatViewModel`: picked photos, videos and files
 * in a preview before they are sent, a photo from the camera, a contact, the device's location, a poll, and cancelling
 * uploads.
 *
 * - **Preview** ([preview]): picked items show at once, each being prepared ([AttachmentRepository.prepare]) one after
 *   the other, then ready; an item that fails is dropped with a snackbar. Items can be removed; closing the preview
 *   ([dismissPreview]) stops what is being prepared and deletes the copies. More picked from the same kind of picker
 *   join the preview; from the other kind, they replace it. The [composer]'s text is its caption ([CaptionHandoff]):
 *   lent as the preview opens, given back as it is once the preview closes without sending.
 * - **Sending** ([sendPreview], [sendContact], [sendLocation], [sendSticker], [sendPoll]) closes what was open at
 *   once, takes the composer's reply along ([ReplyHandoff]), and sends; a refusal gives the reply and the caption back
 *   with a snackbar ([ChatEffect.ShowError]), a scheduled message is confirmed ([ChatEffect.MessageScheduled]). A
 *   refused poll opens again as it was.
 * - **Without compression** ([setOriginal]; on at first where Data and storage says so, [originalByDefault]): the
 *   gallery's photos and videos are prepared again from their URIs when sent, as files at their size without their
 *   metadata (`AttachmentKind.Original`); one that cannot be keeps its compressed copy.
 * - **Shared files** ([addShared], direct share) join the preview like picked ones, their text as its caption.
 * - **Editing a photo** ([editPhoto], `docs/adr/0054-photo-editor.md`): the photo editor opens on the photo's
 *   unedited copy, from its previous edit; the edit it hands back ([photoEdited]) is applied to that copy as a new
 *   photo, which is what shows and is sent, the copy kept so that editing again starts from it. One that cannot be
 *   applied leaves the photo as it was and holds the preview ([PreviewItem.Ready.editFailed]) until editing again,
 *   which starts from it, applies or undoes it. Sent without compression, the original gets the edit the photo shows.
 * - **Replacing media** ([pickReplacement], `REQUIREMENTS.md` FR-C6): content picked to replace the media of a message
 *   being edited opens in a preview of its own, one item without a caption (the edit's text is the caption), which
 *   [takeReplacement] hands over once ready, its copy then the taker's.
 * - **Camera** and **Video** ([takePhoto], [recordVideo]): a new file for the camera app ([ChatEffect.LaunchCamera]),
 *   whose photo or video joins the preview ([photoTaken]); not taken, the file is deleted.
 * - **Process death**: the preview's ready attachments with their edits, the poll form and the camera's file are kept
 *   in [savedState]; items still being prepared are dropped, as their picker's grant does not survive, and an edit that
 *   was being applied is kept as one that could not be. One whose copy is gone by then is dropped with a snackbar, as
 *   is the poll's photo. The composer keeps the caption, and gets it back where no preview is left ([start]).
 *
 * Runs in [scope], the view model's, on the main thread like the text fields, keeping the poll form in [savedState]
 * from [start] on. [release] deletes what was never sent when the conversation is left, but not when Android destroyed
 * only its screen, which comes back with [savedState] ([SavedInBackground]). What the preview and the poll
 * form send goes on in [sendScope], which outlives it: preparing a photo again without compression takes a while. What
 * comes of it by then goes to [afterLeaving], with the caption and the reply.
 */
@Suppress("TooManyFunctions") // An entry point per thing the attach menu does, as in ChatComposer.
internal class ChatAttachments(
    parts: ChatPartContext,
    private val repository: AttachmentRepository,
    private val composer: CaptionHandoff,
    private val afterLeaving: AfterLeaving,
    private val originalByDefault: () -> Boolean = { false },
    private val pollLimits: suspend () -> PollLimits = { PollLimits() },
    private val now: () -> Long = { System.currentTimeMillis() / MILLIS_PER_SECOND },
) {
    private val chatId = parts.chatId
    private val savedState = parts.savedState
    private val scope = parts.scope
    private val sendScope = parts.sendScope
    private val onEffect = parts.onEffect

    /** The form of a new poll. */
    val poll = PollEditor(savedState.restoredPoll())

    /** The form of a new checklist. */
    val checklist = ChecklistEditor(savedState.restoredChecklist())

    private var nextKey = 0L

    private val mutablePreview =
        MutableStateFlow(
            savedState.restoredPreview(repository::discard)?.let { (kind, items) ->
                val ready = items.map { it.copy(key = nextKey++) }
                PreviewDraft(
                    kind,
                    ready.toPersistentList(),
                    replacing = savedState[KEY_REPLACING],
                    editing = savedState[KEY_EDITING],
                )
            },
        )

    /** The picked items before they are sent; null while there is no preview. */
    val preview: StateFlow<PreviewDraft?> = mutablePreview.asStateFlow()

    private val mutablePollOpen = MutableStateFlow(savedState.restoredPollOpen())

    /** Whether the poll form is open. */
    val isPollOpen: StateFlow<Boolean> = mutablePollOpen.asStateFlow()

    private val mutableChecklistOpen = MutableStateFlow(savedState.restoredChecklistOpen())

    /** Whether the checklist form is open. */
    val isChecklistOpen: StateFlow<Boolean> = mutableChecklistOpen.asStateFlow()

    /** The jobs preparing picked files, which closing the preview stops. */
    private val preparing = mutableSetOf<Job>()

    /**
     * The gallery's URIs of the preview's photos and videos, by item, to prepare them again without compression when
     * sent so; lost with the process, as the picker's grants are.
     */
    private val sources = mutableMapOf<Long, String>()

    /** Whether [savedState] brings the conversation back after [release]. */
    private val background = SavedInBackground(savedState)

    /** Whether the conversation was left ([release]): nothing shows what still comes of a send. */
    private var isLeft = false

    /** Whether the poll of the closed form is being sent, its photo with it. */
    private var isSendingPoll = false

    /** Starts keeping the forms in [savedState], once, after the composer started. */
    fun start() {
        // The process died while everything picked was still being prepared.
        if (mutablePreview.value == null) composer.returnText()
        scope.launch { dropMissing() }
        scope.launch { snapshotFlow { poll.draft }.collect { savedState.savePoll(isPollOpen.value, it) } }
        scope.launch {
            snapshotFlow { checklist.draft }.collect { savedState.saveChecklist(isChecklistOpen.value, it) }
        }
    }

    /** The conversation shows: [release] then deletes what was never sent, unless it is saved again. */
    fun onStarted() = background.onStarted()

    /**
     * Drops what was restored of the preview and the poll form but whose copy is gone, as of a preview left for longer
     * than copies are kept. An edited photo goes with its unedited copy, which sending without compression and editing
     * again start from.
     */
    private suspend fun dropMissing() {
        val restored = mutablePreview.value?.files.orEmpty() + listOfNotNull(poll.photo)
        val missing = repository.missing(restored).toSet()
        if (missing.isEmpty()) return
        onEffect(ChatEffect.ShowError(DomainError.FileUnavailable))
        if (poll.photo?.let { it in missing } == true) poll.photo = null
        val items =
            mutablePreview.value
                ?.items
                .orEmpty()
                .filterIsInstance<PreviewItem.Ready>()
        items.filter { item -> item.files.any { it in missing } }.forEach { remove(it.key) }
    }

    /** Photos and videos from the Photo Picker, by their URIs. */
    fun pickMedia(uris: List<String>) = pick(uris, AttachmentKind.Media)

    /** Files from the document picker, by their URIs. */
    fun pickFiles(uris: List<String>) = pick(uris, AttachmentKind.Document)

    /**
     * Files shared into the chat (`REQUIREMENTS.md` FR-N2, direct share), by their URIs, read with the grant they came
     * with: they join the preview as [kind] says, as picked ones do, [text] becoming its caption after what it holds.
     * What the composer holds stays there.
     */
    fun addShared(
        uris: List<String>,
        kind: AttachmentKind,
        text: FormattedText,
    ) {
        pick(uris, kind, isShared = true)
        if (text.text.isBlank() || mutablePreview.value == null) return
        val current = composer.caption.content
        composer.caption.setContent(if (current.text.isBlank()) text else current.followedBy(text))
    }

    /** Asks the camera app for a photo, into a new file of the app's cache. */
    fun takePhoto() = launchCamera(video = false)

    /** Asks the camera app for a video, into a new file of the app's cache. */
    fun recordVideo() = launchCamera(video = true)

    private fun launchCamera(video: Boolean) {
        scope.launch {
            when (val file = if (video) repository.newCameraVideoFile() else repository.newCameraFile()) {
                is Outcome.Success -> {
                    savedState[KEY_CAMERA_FILE] = file.value
                    savedState[KEY_CAMERA_VIDEO] = video
                    onEffect(ChatEffect.LaunchCamera(file.value, video))
                }

                is Outcome.Failure -> {
                    onEffect(ChatEffect.ShowError(file.error))
                }
            }
        }
    }

    /** The camera app returned: with a photo or video if [taken], which joins the preview; else its file is deleted. */
    fun photoTaken(taken: Boolean) {
        val path = savedState.remove<String>(KEY_CAMERA_FILE) ?: return
        val video = savedState.remove<Boolean>(KEY_CAMERA_VIDEO) == true
        if (!taken) {
            repository.discardCameraFile(path)
            return
        }
        val key = startItems(AttachmentKind.Media, count = 1).single()
        track(
            scope.launch {
                finish(key, if (video) repository.prepareCameraVideo(path) else repository.prepareCameraPhoto(path))
            },
        )
    }

    /** Removes item [key] from the preview, deleting its copy; the preview closes with its last item. */
    fun remove(key: Long) {
        val draft = mutablePreview.value ?: return
        val item = draft.items.firstOrNull { it.key == key } ?: return
        (item as? PreviewItem.Ready)?.let { repository.discard(it.files) }
        val items = draft.items.removing(item)
        sources -= key
        if (items.isEmpty()) close() else setPreview(draft.copy(items = items, offersOriginal = offersOriginal()))
    }

    /** The preview's photos and videos go without compression ([original]), or compressed. */
    fun setOriginal(original: Boolean) {
        val draft = mutablePreview.value?.takeIf { it.offersOriginal } ?: return
        setPreview(draft.copy(original = original))
    }

    /** Closes the preview without sending: what is being prepared stops, and the copies are deleted. */
    fun dismissPreview() {
        val draft = mutablePreview.value ?: return
        repository.discard(draft.files)
        close()
    }

    /**
     * Content picked at [uri] to replace the media of message [messageId], being edited, as [kind] says: it opens in a
     * preview of its own, being prepared, in place of any other.
     */
    fun pickReplacement(
        uri: String,
        kind: AttachmentKind,
        messageId: Long,
    ) {
        dismissPreview()
        val key = nextKey++
        setPreview(PreviewDraft(kind, persistentListOf(PreviewItem.Preparing(key)), replacing = messageId))
        track(scope.launch { finish(key, repository.prepare(uri, kind)) })
    }

    /**
     * Takes the replacement out of its preview once it is ready, closing the preview without deleting its copy, which
     * is the caller's then; null while there is none, or it is not ready.
     */
    fun takeReplacement(): Replacement? {
        val draft = mutablePreview.value?.takeIf { it.isReady }
        val messageId = draft?.replacing
        val attachment = draft?.attachments?.singleOrNull()
        if (messageId == null || attachment == null) return null
        setPreview(null)
        return Replacement(messageId, attachment)
    }

    /**
     * Opens the photo editor on photo item [key] ([ChatEffect.OpenPhotoEditor]): on its unedited copy, from its
     * previous edit if it has one, also one that could not be applied. Not for an item whose edit is being applied, nor
     * in a replacement's preview.
     */
    fun editPhoto(key: Long) {
        val draft = mutablePreview.value?.takeIf { it.replacing == null }
        val item = draft?.ready(key)?.takeUnless { it.isApplying }
        val photo = item?.unedited
        if (draft == null || item == null || photo == null) return
        PhotoEditorTrace.begin()
        val requestKey = EDIT_REQUEST_PREFIX + photo.path
        setPreview(draft.copy(editing = requestKey))
        onEffect(ChatEffect.OpenPhotoEditor(photo.path, requestKey, item.lastEdit))
    }

    /**
     * The photo editor opened with [requestKey] handed back [edit]: applied to the photo's unedited copy as a new
     * photo, in place of the one shown, whose copy is deleted; an edit that changes nothing takes the photo back to
     * its copy. One that cannot be applied leaves the photo as it was, the edit kept for the next opening.
     * Nothing for an editor this preview did not open, or a photo removed meanwhile.
     */
    fun photoEdited(
        requestKey: String,
        edit: SavedPhotoEdit,
    ) {
        val draft = mutablePreview.value?.takeIf { it.editing == requestKey } ?: return
        setPreview(draft.copy(editing = null))
        val path = requestKey.removePrefix(EDIT_REQUEST_PREFIX)
        val item = draft.items.firstOrNull { (it as? PreviewItem.Ready)?.unedited?.path == path } as? PreviewItem.Ready
        val source = item?.unedited
        if (item == null || source == null) return
        when {
            // What the photo shows already.
            edit == (item.edited?.edit ?: UNEDITED) -> {
                replace(item.key) { it.copy(unapplied = null, isEditLost = false) }
            }

            edit == UNEDITED -> {
                repository.discard(listOf(item.attachment))
                replace(item.key) { PreviewItem.Ready(it.key, source) }
            }

            else -> {
                val room = draft.items.editsRoom()
                replace(item.key) { it.copy(isApplying = true, unapplied = edit, isEditLost = false) }
                track(scope.launch { apply(item.key, source, edit, room) })
            }
        }
    }

    /** Sends the preview's items with its caption as [options] say, once all are ready, also if the chat is left. */
    fun sendPreview(options: SendOptions) {
        val draft = mutablePreview.value?.takeIf { it.isReady && it.replacing == null } ?: return
        val unedited = draft.files - draft.attachments.toSet()
        setPreview(null)
        val caption = composer.takeCaption()
        val replyTo = composer.takeReply()
        val originals =
            if (draft.original) {
                draft.items.mapNotNull { item ->
                    sources[item.key]?.let { item to it }
                }
            } else {
                emptyList()
            }
        sources.clear()
        sendScope.launch {
            val attachments = if (originals.isEmpty()) draft.attachments else withOriginals(draft, originals.toMap())
            // The edited photos go; the copies they were edited from are no longer needed.
            repository.discard(unedited)
            val result = repository.send(chatId, attachments, caption.content, options, replyTo)
            reportSent(result, options, replyTo, caption)
        }
    }

    /**
     * The preview's attachments with each of [originals] prepared again from its gallery URI without compression, in
     * their order, with its edit if it has one; one that fails to keeps its compressed copy, which holds no metadata
     * either.
     */
    private suspend fun withOriginals(
        draft: PreviewDraft,
        originals: Map<PreviewItem, String>,
    ): List<Attachment> =
        draft.items.mapNotNull { item ->
            val ready = item as? PreviewItem.Ready ?: return@mapNotNull null
            val compressed = ready.attachment
            val uri = originals[item] ?: return@mapNotNull compressed
            val edit = ready.edited?.edit
            val prepared =
                if (edit == null) {
                    repository.prepare(uri, AttachmentKind.Original)
                } else {
                    withEdit(edit) { repository.prepare(uri, AttachmentKind.Original, it) }
                }
            when (val original = prepared) {
                is Outcome.Success -> original.value.also { repository.discard(listOf(compressed)) }
                is Outcome.Failure -> compressed
            }
        }

    /** Sends the contact the contact picker returned at [uri], read while its grant lasts. */
    fun sendContact(uri: String) {
        scope.launch {
            when (val contact = repository.readContact(uri)) {
                is Outcome.Success -> {
                    val replyTo = composer.takeReply()
                    val sent = repository.sendContact(chatId, contact.value, replyTo = replyTo)
                    report(sent, SendOptions(), replyTo)
                }

                is Outcome.Failure -> {
                    onEffect(ChatEffect.ShowError(contact.error))
                }
            }
        }
    }

    /** Sends [location], the device's, as [options] say, with the composer's reply. */
    fun sendLocation(
        location: DeviceLocation,
        options: SendOptions,
    ) {
        val replyTo = composer.takeReply()
        scope.launch { report(repository.sendLocation(chatId, location, options, replyTo), options, replyTo) }
    }

    /** Sends [sticker], tapped in the composer's sticker panel, at once, with the composer's reply. */
    fun sendSticker(sticker: Sticker) {
        val replyTo = composer.takeReply()
        val options = SendOptions()
        scope.launch { report(repository.sendSticker(chatId, sticker, options, replyTo), options, replyTo) }
    }

    /**
     * Files the keyboard inserted into the composer ([ChatEvent.KeyboardFiles]), its grant on them held until they are
     * copied, then released: a possible sticker is sent at once as one ([AttachmentRepository.sendStickerImage]), with
     * the composer's reply, if its image has transparent pixels ([AttachmentRepository.isStickerImage]); anything else
     * opens in the preview as picked files do, copied at once.
     */
    fun receiveFromKeyboard(event: ChatEvent.KeyboardFiles) {
        val kind = if (event.isMedia) AttachmentKind.Media else AttachmentKind.Document
        val uri = event.uris.singleOrNull()
        if (event.route != ReceivedRoute.Sticker || uri == null) {
            pick(event.uris, kind, event.grant)
            return
        }
        scope.launch {
            var handedOn = false
            try {
                if (repository.isStickerImage(uri)) {
                    val replyTo = composer.takeReply()
                    val options = SendOptions()
                    report(repository.sendStickerImage(chatId, uri, options, replyTo), options, replyTo)
                } else {
                    pick(event.uris, kind, event.grant)
                    handedOn = true
                }
            } finally {
                if (!handedOn) event.grant?.release()
            }
        }
    }

    /** Sends a greeting sticker in reply to member join message [messageId] ("Wave"). */
    fun wave(messageId: Long) {
        val replyTo = ReplyTarget(messageId)
        val options = SendOptions()
        scope.launch { report(repository.sendGreetingSticker(chatId, replyTo, options), options, replyTo) }
    }

    /**
     * Sends the GIF of [event], tapped in the composer's GIF tab, at once, with the composer's reply and its text as
     * the caption, below the GIF or above it.
     */
    fun sendAnimation(event: ChatEvent.SendAnimation) {
        val caption = composer.takeText()
        val replyTo = composer.takeReply()
        val options = SendOptions()
        scope.launch {
            val result =
                repository.sendAnimation(
                    chatId,
                    event.animation,
                    options,
                    replyTo,
                    caption?.content,
                    event.captionAbove,
                )
            report(result, options, replyTo, caption)
        }
    }

    /**
     * Opens the poll form; for a bot's keyboard button, requiring a quiz ([requiredQuiz] true) or a regular poll
     * (false), else the user's choice.
     */
    fun openPoll(requiredQuiz: Boolean? = null) {
        poll.require(requiredQuiz)
        setPollOpen(true)
        loadPollLimits()
    }

    /** Reads what Telegram allows in a poll, for the open form (also after process death). */
    fun loadPollLimits() {
        scope.launch { poll.limits = pollLimits() }
    }

    /** Closes the poll form, emptying it and deleting its photo's copy. */
    fun dismissPoll() {
        setPollOpen(false)
        poll.photo?.let { repository.discard(listOf(it)) }
        poll.clear()
    }

    /**
     * Prepares the photo picked at [uri] for the poll, in place of the one it had (whose copy is deleted); anything
     * that is not a photo is a snackbar.
     */
    fun pickPollPhoto(uri: String) {
        poll.isPreparingPhoto = true
        scope.launch {
            val result = repository.prepare(uri, AttachmentKind.Media)
            poll.isPreparingPhoto = false
            when (val prepared = (result as? Outcome.Success)?.value) {
                is Attachment.Photo -> {
                    poll.photo?.let { repository.discard(listOf(it)) }
                    poll.photo = prepared
                }

                null -> {
                    onEffect(ChatEffect.ShowError((result as Outcome.Failure).error))
                }

                else -> {
                    repository.discard(listOf(prepared))
                    onEffect(ChatEffect.PollPhotoOnly)
                }
            }
        }
    }

    /** Takes the poll's photo away, deleting its copy. */
    fun removePollPhoto() {
        poll.photo?.let { repository.discard(listOf(it)) }
        poll.photo = null
    }

    /**
     * Sends the poll as [options] say, anonymous in a channel ([inChannel]), if it is complete, also if the chat is
     * left: the form closes at once, and empties once the poll is sent; a refused poll opens again as it was.
     */
    fun sendPoll(
        options: SendOptions,
        inChannel: Boolean,
    ) {
        val newPoll = poll.poll(forceAnonymous = inChannel, now = now()) ?: return
        setPollOpen(false)
        val replyTo = composer.takeReply()
        isSendingPoll = true
        sendScope.launch {
            val result = repository.sendPoll(chatId, newPoll, options, replyTo)
            isSendingPoll = false
            when {
                result is Outcome.Success -> poll.clear()
                isLeft -> dismissPoll()
                else -> setPollOpen(true)
            }
            reportSent(result, options, replyTo)
        }
    }

    /** Opens the checklist form. */
    fun openChecklist() {
        setChecklistOpen(true)
    }

    /** Closes the checklist form, emptying it. */
    fun dismissChecklist() {
        setChecklistOpen(false)
        checklist.clear()
    }

    /**
     * Sends the checklist as [options] say, if it is complete: the form closes at once, and empties once the checklist
     * is sent; a refused checklist opens again as it was.
     */
    fun sendChecklist(options: SendOptions) {
        val newChecklist = checklist.checklist() ?: return
        setChecklistOpen(false)
        val replyTo = composer.takeReply()
        scope.launch {
            val result = repository.sendChecklist(chatId, newChecklist, options, replyTo)
            if (result is Outcome.Success) checklist.clear() else setChecklistOpen(true)
            report(result, options, replyTo)
        }
    }

    /** Stops sending the messages [messageIds], still being sent, which deletes them. */
    fun cancelUpload(messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        scope.launch {
            repository.cancelUpload(chatId, messageIds).onFailure { onEffect(ChatEffect.ShowError(it)) }
        }
    }

    /**
     * The conversation's view model is cleared. The user left it: the copies of a preview and a poll never sent, and a
     * camera file never used, are deleted. Those being sent ([sendScope]) stay, also the photo of a poll, which its
     * closed form still holds. If Android destroyed only the screen, they all stay for when it comes back; copies
     * nothing comes back for go with those too old (`UploadCleaner`).
     */
    fun release() =
        TeardownTrace.section("chat.attachments.release") {
            isLeft = true
            if (!background.isSaved) discardUnsent()
        }

    private fun discardUnsent() {
        mutablePreview.value?.let { repository.discard(it.files) }
        savedState.get<String>(KEY_CAMERA_FILE)?.let(repository::discardCameraFile)
        poll.photo?.takeUnless { isSendingPoll }?.let { repository.discard(listOf(it)) }
    }

    private fun pick(
        uris: List<String>,
        kind: AttachmentKind,
        grant: ContentGrant? = null,
        isShared: Boolean = false,
    ) {
        if (uris.isEmpty()) return
        val keys = startItems(kind, uris.size, isShared)
        // A keyboard's files cannot be read again once its grant is released, so they go as they were prepared.
        if (kind == AttachmentKind.Media && grant == null) {
            sources += keys.zip(uris)
            mutablePreview.value?.let { setPreview(it.copy(offersOriginal = true)) }
        }
        track(
            scope.launch {
                try {
                    // One at a time: preparing photos decodes large bitmaps.
                    keys.zip(uris).forEach { (key, uri) -> finish(key, repository.prepare(uri, kind)) }
                } finally {
                    grant?.release()
                }
            },
        )
    }

    /**
     * Adds [count] items being prepared to the preview, opening it if needed, with the composer's text as its caption
     * unless they are shared from another app ([isShared]), and returns their keys. A preview of the other [kind] is
     * replaced, its copies deleted.
     */
    private fun startItems(
        kind: AttachmentKind,
        count: Int,
        isShared: Boolean = false,
    ): List<Long> {
        val current = mutablePreview.value?.takeIf { it.kind == kind && it.replacing == null }
        if (current == null) {
            dismissPreview()
            if (!isShared) composer.lendText()
        }
        val keys = List(count) { nextKey++ }
        val items = (current?.items ?: persistentListOf()).addingAll(keys.map { PreviewItem.Preparing(it) })
        val original = current?.original ?: (kind == AttachmentKind.Media && originalByDefault())
        setPreview(PreviewDraft(kind, items, current?.offersOriginal == true, original))
        return keys
    }

    /**
     * Item [key] is prepared: ready with its attachment, or dropped with a snackbar. A removed item, or a closed
     * preview, deletes the copy instead.
     */
    private fun finish(
        key: Long,
        result: Outcome<Attachment>,
    ) {
        val draft = mutablePreview.value
        val index = draft?.items?.indexOfFirst { it.key == key } ?: -1
        when {
            result is Outcome.Failure -> {
                onEffect(ChatEffect.ShowError(result.error))
                if (draft != null && index >= 0) remove(key)
            }

            draft == null || index < 0 -> {
                repository.discard(listOf((result as Outcome.Success).value))
            }

            else -> {
                val ready = PreviewItem.Ready(key, (result as Outcome.Success).value)
                setPreview(draft.copy(items = draft.items.replacingAt(index, ready)))
            }
        }
    }

    /**
     * Applies [edit] to [source], photo item [key]'s unedited copy ([applied]), once it is kept as the saved state can
     * hold it: in a file when it takes more than [room] bytes.
     */
    private suspend fun apply(
        key: Long,
        source: Attachment.Photo,
        edit: SavedPhotoEdit,
        room: Int,
    ) {
        val kept = if (edit is SavedPhotoEdit.Whole) repository.savedEdit(source.path, edit.edit, room) else edit
        replace(key) { it.copy(unapplied = kept) }
        applied(key, source, kept, withEdit(kept) { repository.edit(source, it) })
    }

    /** What [use] makes of the edit [saved] keeps, read from its file if it is in one; without it, it fails. */
    private suspend inline fun <T> withEdit(
        saved: SavedPhotoEdit,
        use: (PhotoEdit) -> Outcome<T>,
    ): Outcome<T> =
        when (val edit = repository.readEdit(saved)) {
            is Outcome.Success -> use(edit.value)
            is Outcome.Failure -> Outcome.Failure(DomainError.PhotoEditFailed)
        }

    /**
     * [edit] was applied to [source], photo item [key]'s unedited copy, as [result]: the item shows the new photo,
     * the one it showed deleted, or it shows as it was, [edit] still its [PreviewItem.Ready.unapplied], which the
     * preview says itself. A removed item, or a closed preview, deletes the new photo instead.
     */
    private fun applied(
        key: Long,
        source: Attachment.Photo,
        edit: SavedPhotoEdit,
        result: Outcome<Attachment.Photo>,
    ) {
        val item = mutablePreview.value?.ready(key)
        when (result) {
            is Outcome.Failure -> {
                replace(key) { it.copy(isApplying = false) }
            }

            is Outcome.Success -> {
                if (item == null) {
                    repository.discard(listOf(result.value))
                } else {
                    if (item.edited != null) repository.discard(listOf(item.attachment))
                    replace(key) { PreviewItem.Ready(key, result.value, EditedPhoto(source, edit)) }
                }
            }
        }
    }

    /** Puts [change] of ready item [key] in its place in the preview, if it is still there. */
    private fun replace(
        key: Long,
        change: (PreviewItem.Ready) -> PreviewItem.Ready,
    ) {
        val draft = mutablePreview.value ?: return
        val index = draft.items.indexOfFirst { it.key == key }
        val item = draft.items.getOrNull(index) as? PreviewItem.Ready ?: return
        setPreview(draft.copy(items = draft.items.replacingAt(index, change(item))))
    }

    private fun track(job: Job) {
        preparing += job
        job.invokeOnCompletion { preparing -= job }
    }

    /** Whether a photo or video of the preview came from the gallery, and so may go without compression. */
    private fun offersOriginal(): Boolean = sources.isNotEmpty()

    private fun close() {
        sources.clear()
        preparing.toList().forEach(Job::cancel)
        setPreview(null)
        composer.returnText()
    }

    /** [report] of a send in [sendScope] with [caption]; it goes to [afterLeaving] once the conversation is left. */
    private suspend fun reportSent(
        result: Outcome<Unit>,
        options: SendOptions,
        replyTo: ReplyTarget?,
        caption: SentCaption? = null,
    ) {
        when {
            !isLeft -> report(result, options, replyTo, caption)
            result is Outcome.Failure -> afterLeaving.onRefused(result.error, caption, replyTo)
            else -> caption?.let { afterLeaving.onSent(it) }
        }
    }

    /**
     * What came of a send with [caption]: a scheduled message confirmed, or the error with the caption and the reply
     * given back.
     */
    private fun report(
        result: Outcome<Unit>,
        options: SendOptions,
        replyTo: ReplyTarget?,
        caption: SentCaption? = null,
    ) {
        when (result) {
            is Outcome.Success -> {
                caption?.let(composer::onCaptionSent)
                options.scheduledAt?.let { onEffect(ChatEffect.MessageScheduled(it)) }
            }

            is Outcome.Failure -> {
                val place = caption?.let(composer::restoreCaption)
                replyTo?.let(composer::restoreReply)
                onEffect(ChatEffect.ShowError(result.error, place))
            }
        }
    }

    private fun setPreview(draft: PreviewDraft?) {
        mutablePreview.value = draft
        savedState.savePreview(draft?.kind, draft?.items.orEmpty())
        savedState[KEY_REPLACING] = draft?.replacing
        savedState[KEY_EDITING] = draft?.editing
    }

    private fun setPollOpen(open: Boolean) {
        mutablePollOpen.value = open
        savedState.savePoll(open, poll.draft)
    }

    private fun setChecklistOpen(open: Boolean) {
        mutableChecklistOpen.value = open
        savedState.saveChecklist(open, checklist.draft)
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L

        /** The message whose media the preview replaces, for process death. */
        const val KEY_REPLACING = "chat.attachReplacing"

        /** The request key of the photo editor opened on a photo of the preview, for process death. */
        const val KEY_EDITING = "chat.attachEditing"

        /** The edit that changes nothing, of the unedited photo. */
        val UNEDITED = SavedPhotoEdit.Whole(PhotoEdit())

        /** What the photo editor's request key starts with, before the path of the photo it opened on. */
        const val EDIT_REQUEST_PREFIX = "attach:"
    }
}

/**
 * The picked items of the preview, of one [kind], in their order; with [replacing], the one item that replaces the
 * media of that message, being edited.
 */
internal data class PreviewDraft(
    val kind: AttachmentKind,
    val items: PersistentList<PreviewItem>,
    val offersOriginal: Boolean = false,
    val original: Boolean = false,
    val replacing: Long? = null,
    val editing: String? = null,
) {
    val isReady: Boolean get() = items.isNotEmpty() && items.none { it.holdsSending }

    val attachments: List<Attachment> get() = items.mapNotNull { (it as? PreviewItem.Ready)?.attachment }

    /** The copies the preview holds: its attachments, and the unedited copies of its edited photos. */
    val files: List<Attachment> get() = items.flatMap { (it as? PreviewItem.Ready)?.files.orEmpty() }

    /** Ready item [key]; null if it is not there, or not ready. */
    fun ready(key: Long): PreviewItem.Ready? = items.firstOrNull { it.key == key } as? PreviewItem.Ready
}

/** The copies this item holds: its attachment, and the unedited copy of an edited photo. */
private val PreviewItem.Ready.files: List<Attachment>
    get() = listOfNotNull(attachment, edited?.source)

/** What [ChatAttachments.takeReplacement] hands over: the [attachment] that replaces message [messageId]'s media. */
internal class Replacement(
    val messageId: Long,
    val attachment: Attachment,
)

/**
 * How a message sent from elsewhere than the composer's text field (an attachment, a contact, a poll) takes the
 * composer's reply along, as a text message does: `ChatComposer`.
 */
internal interface ReplyHandoff {
    /** What the composer replies to, which ends the reply; null if it replies to nothing. */
    fun takeReply(): ReplyTarget?

    /** Replies as [target] again after the message that took it was refused, unless the composer moved on. */
    fun restoreReply(target: ReplyTarget)
}
