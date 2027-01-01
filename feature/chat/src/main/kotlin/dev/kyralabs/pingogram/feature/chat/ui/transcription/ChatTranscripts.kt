package dev.kyralabs.pingogram.feature.chat.ui.transcription

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Transcript
import dev.kyralabs.pingogram.core.domain.model.TranscriptionResult
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.TranscriptionEffect
import dev.kyralabs.pingogram.feature.chat.ui.TranscriptionEvent
import dev.kyralabs.pingogram.feature.chat.ui.findById
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Voice message transcription in the conversation of chat [chatId], for `ChatViewModel` (`docs/DESIGN_SYSTEM.md` §6
 * "Voice message transcription", the owner's board 28): what the voice and round video bubbles show of their
 * transcripts ([bubbles], copied into their bubbles as translations are), made on the device only.
 *
 * - **Available** ([isAvailable]) on Android 13 and later with an on-device recognizer; elsewhere the button is not
 *   shown and nothing here runs.
 * - **Transcribe** ([TranscriptionEvent.Transcribe]): a transcript kept on the device shows at once; otherwise the
 *   message's file is downloaded (visible priority) and transcribed, one message at a time, the bubble saying so
 *   meanwhile. The first transcript made on the device says "On this phone" (`TranscriptionSettings.noticeShown`).
 *   Android's recognizer needs the microphone permission: without it a snackbar explains and asks
 *   ([TranscriptionEffect.ExplainMicrophone]), and the message is transcribed once it is granted.
 * - **Automatically** (`TranscriptionSettings.automatic`): other people's voice and round video messages on screen
 *   ([onVisible]) are transcribed as they show, once each, never asking for the permission; the user's own keep the
 *   button. "Hide text" hides an automatic transcript until the button shows it again.
 * - **No language ready**: once the chat is in front again ([onStarted]) and a language is, the message whose
 *   "Download a language" was tapped is transcribed, and the others that said so have their button again.
 * - **Language** ([languages]): the one chosen for the chat, else the one that fits the user's. Where two or more are
 *   ready, each text offers them ([TranscriptionEvent.ChooseLanguage]): it is made again in the one chosen, which the
 *   chat then keeps for its next ones, and stays as it was where that fails.
 * - **Kept**: transcripts in [repositories]' `TranscriptRepository`, on the device; which bubbles show their text,
 *   hid it or show it whole survive process death ([choices]); failures only while the view model lives.
 *
 * Runs in [scope], the view model's, on the main thread; [bubbles] may be collected on another dispatcher.
 */
internal class ChatTranscripts(
    private val chatId: Long,
    private val repositories: TranscriptionRepositories,
    private val history: Flow<ChatHistory>,
    savedState: SavedStateHandle,
    private val scope: CoroutineScope,
    private val onEffect: (ChatEffect) -> Unit,
) {
    private val transcriber = repositories.transcriber
    private val files = repositories.files

    /** Whether the device can transcribe, which shows the bubbles' button. */
    val isAvailable: Boolean = transcriber.isAvailable

    private val choices = TranscriptChoices(savedState)

    private val languages = ChatSpeechLanguages(chatId, transcriber, repositories.transcripts)

    /** The messages being transcribed. */
    private val pending = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())

    /** The messages that could not be transcribed, with why. */
    private val failures = MutableStateFlow<PersistentMap<Long, BubbleTranscript>>(persistentMapOf())

    /** The transcripts kept for this chat, by message. */
    private val saved: StateFlow<ImmutableMap<Long, Transcript>> =
        repositories.transcripts
            .transcripts(chatId)
            .stateIn(scope, SharingStarted.Lazily, persistentMapOf())

    /** The messages on screen. */
    private val visible = MutableStateFlow<Set<Long>>(emptySet())

    /** Whether a message on screen shows its text. */
    private val showsText: Flow<Boolean> =
        combine(visible, choices.state, saved) { visible, choices, saved ->
            visible.any { id -> saved[id]?.let { choices.shows(id, it) } == true }
        }

    /** The request of each message in [pending]; only on the main thread. */
    private val jobs = mutableMapOf<Long, Job>()

    /** The messages automatic transcription asked for already, once each per view model. */
    private val attempted = mutableSetOf<Long>()

    /** One recognizer at a time: the device's works on one audio stream, and closing one can end another's work. */
    private val recognizer = Mutex()

    private val microphone = MicrophoneRequest(onEffect)

    /** The message whose "Download a language" was tapped, to transcribe once one is ready. */
    private var awaitingLanguage: Long? = null

    /** Asks whether a language is ready, after [onStarted]. */
    private var languageCheck: Job? = null

    /** What the bubbles show, by message id: only the bubbles with something to show. */
    val bubbles: Flow<ImmutableMap<Long, BubbleTranscript>> =
        combine(
            choices.state,
            pending,
            failures,
            saved,
            languages.state,
        ) { choices, pending, failures, saved, languages ->
            if (!isAvailable && saved.isEmpty()) return@combine persistentMapOf()
            buildMap {
                saved.forEach { (id, transcript) ->
                    if (choices.shows(id, transcript)) {
                        put(
                            id,
                            BubbleTranscript.Shown(
                                text = transcript.text,
                                isAutomatic = transcript.isAutomatic,
                                showsNotice = transcript.isFirst,
                                isExpanded = id in choices.expanded,
                                languages = languages.of(id, transcript),
                            ),
                        )
                    }
                }
                failures.forEach { (id, failure) -> if (id in choices.shown && id !in saved) put(id, failure) }
                pending.forEach { id ->
                    if (id in choices.shown ||
                        id !in choices.hidden
                    ) {
                        put(id, BubbleTranscript.Transcribing)
                    }
                }
            }.toImmutableMap()
        }.onStart { emit(persistentMapOf()) }
            .distinctUntilChanged()

    fun onEvent(event: TranscriptionEvent) {
        when (event) {
            is TranscriptionEvent.Transcribe -> transcribe(event.messageId)
            is TranscriptionEvent.Hide -> hide(event.messageId)
            is TranscriptionEvent.ShowMore -> choices.showWhole(event.messageId)
            is TranscriptionEvent.ChooseLanguage -> chooseLanguage(event.messageId, event.language)
            is TranscriptionEvent.OpenLanguages -> openLanguages(event.messageId)
            is TranscriptionEvent.PermissionAnswered -> microphone.onAnswered(event.granted)
        }
    }

    /**
     * The chat is in front. The recognizer is asked once for its languages: at once where messages say that none is
     * ready, and the one that led to the languages' page is transcribed if one is now; else as soon as a text shows on
     * screen, which offers them, so that a chat opens without the recognizer.
     */
    fun onStarted() {
        if (!isAvailable) return
        languageCheck?.cancel()
        languageCheck =
            scope.launch {
                if (failures.value.withoutLanguage.isEmpty()) showsText.first { it }
                // After a transcription under way: asking beside it could end it.
                if (!recognizer.withLock { languages.ask() }) return@launch
                val waiting = failures.value.withoutLanguage
                failures.update { failed -> waiting.fold(failed) { rest, id -> rest.removing(id) } }
                awaitingLanguage?.takeIf { it in waiting }?.let(::transcribe)
                awaitingLanguage = null
                // Automatic transcription found no language for these either: it may ask for them again.
                attempted -= waiting
                onVisible(visible.value)
            }
    }

    private fun openLanguages(messageId: Long) {
        awaitingLanguage = messageId
        onEffect(TranscriptionEffect.OpenLanguages)
    }

    /**
     * Messages [ids] show on screen: with automatic transcription on, other people's voice and round video messages
     * among them that have no transcript are transcribed, once each.
     */
    fun onVisible(ids: Set<Long>) {
        visible.value = ids
        if (!isAvailable || ids.isEmpty()) return
        scope.launch {
            if (!repositories.settings.settings
                    .first()
                    .automatic
            ) {
                return@launch
            }
            val messages = history.first().messages
            ids
                .mapNotNull(messages::findById)
                .filter { !it.isOutgoing && it.isTranscribable && it.id !in saved.value && attempted.add(it.id) }
                .forEach { request(it, automatic = true) }
        }
    }

    private fun transcribe(messageId: Long) {
        choices.show(messageId)
        failures.update { it.removing(messageId) }
        if (messageId in saved.value || messageId in jobs) return
        scope.launch {
            val message = history.first().messages.findById(messageId)
            if (message?.isTranscribable == true) request(message, automatic = false)
        }
    }

    /** Keeps [language] for the chat, and makes message [messageId]'s text again in it unless it is in it already. */
    private fun chooseLanguage(
        messageId: Long,
        language: String,
    ) {
        scope.launch {
            languages.choose(language)
            // No longer in [jobs], a request under way leaves [pending] to this.
            jobs.remove(messageId)?.cancel()
            pending.update { it.removing(messageId) }
            languages.settle(messageId)
            val message = history.first().messages.findById(messageId)
            if (message?.isTranscribable == true && saved.value[messageId]?.language != language) {
                request(message, automatic = false, again = language)
            }
        }
    }

    private fun hide(messageId: Long) {
        choices.hide(messageId)
        failures.update { it.removing(messageId) }
        jobs.remove(messageId)?.cancel()
        pending.update { it.removing(messageId) }
        languages.settle(messageId)
    }

    /** Transcribes [message], unless it is under way: in the chat's language, or [again] in another. */
    private fun request(
        message: Message,
        automatic: Boolean,
        again: String? = null,
    ) {
        val id = message.id
        val (fileId, duration) = message.audio ?: return
        if (id in jobs) return
        if (again == null) pending.update { it.adding(id) } else languages.retry(id, again)
        // Registered before it starts, so a request that ends at once (an immediate dispatcher) is not asked again.
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                val job = coroutineContext.job
                try {
                    val path = files.downloaded(fileId)
                    val result =
                        if (path == null) {
                            TranscriptionResult.Failed
                        } else {
                            val language = again ?: languages.chosen()
                            recognizer.withLock { transcriber.transcribe(path, duration, language) }
                        }
                    if (again == null) onResult(id, result, automatic) else onRetried(id, result, again)
                } finally {
                    if (jobs.remove(id, job)) pending.update { it.removing(id) }
                }
            }
        jobs[id] = job
        job.start()
    }

    private suspend fun onResult(
        messageId: Long,
        result: TranscriptionResult,
        automatic: Boolean,
    ) {
        when (result) {
            is TranscriptionResult.Recognized -> {
                val settings = repositories.settings.settings.first()
                val first = !settings.noticeShown
                val transcript = Transcript(result.text, automatic, isFirst = first, language = result.language)
                repositories.transcripts.save(chatId, messageId, transcript)
                if (first) repositories.settings.markNoticeShown()
            }

            TranscriptionResult.NeedsMicrophonePermission -> {
                // Asked for only on the user's tap, never for an automatic transcript.
                if (!automatic) {
                    choices.forget(messageId)
                    microphone.explain { transcribe(messageId) }
                }
            }

            TranscriptionResult.LanguageUnavailable -> {
                failures.update { it.putting(messageId, BubbleTranscript.LanguageUnavailable) }
            }

            TranscriptionResult.Failed -> {
                failures.update { it.putting(messageId, BubbleTranscript.Failed) }
            }
        }
    }

    /**
     * What came of making message [messageId]'s text again in [language]: only a text in it replaces the old one, and
     * one without words only another without words.
     */
    private suspend fun onRetried(
        messageId: Long,
        result: TranscriptionResult,
        language: String,
    ) {
        val old = saved.value[messageId] ?: Transcript("")
        val text = (result as? TranscriptionResult.Recognized)?.takeIf { it.language == language }?.text
        if (text != null && (text.isNotBlank() || old.text.isBlank())) {
            repositories.transcripts.save(chatId, messageId, old.copy(text = text, language = language))
            languages.settle(messageId)
        } else if (result == TranscriptionResult.NeedsMicrophonePermission) {
            languages.settle(messageId)
            microphone.explain { chooseLanguage(messageId, language) }
        } else {
            languages.retry(messageId, language, failed = true)
        }
    }
}

/** Whether the message is a voice or round video message, which can be transcribed. */
internal val Message.isTranscribable: Boolean
    get() = content is MessageContent.VoiceNote || content is MessageContent.VideoNote

/** The messages among these failures that found no speech language ready. */
private val Map<Long, BubbleTranscript>.withoutLanguage: Set<Long>
    get() = filterValues { it == BubbleTranscript.LanguageUnavailable }.keys

/** The audio's file and length in seconds; null for other content. */
private val Message.audio: Pair<Int, Int>?
    get() =
        when (val content = content) {
            is MessageContent.VoiceNote -> content.voiceNote.file.id to content.voiceNote.duration
            is MessageContent.VideoNote -> content.videoNote.file.id to content.videoNote.duration
            else -> null
        }

/** File [fileId]'s path once it is on the device, downloading it at visible priority; null if it cannot be. */
private suspend fun FileRepository.downloaded(fileId: Int): String? {
    var requested = false
    var failed = false
    return observe(fileId)
        .transformWhile { state ->
            if (state is FileState.Downloaded) {
                emit(state.path)
                false
            } else {
                if (!requested && !(state is FileState.Downloading && state.isActive)) {
                    requested = true
                    failed = download(fileId, DownloadPriority.Visible) is Outcome.Failure
                }
                !failed
            }
        }.firstOrNull()
}
