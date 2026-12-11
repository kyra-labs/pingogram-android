package dev.kyralabs.pingogram.feature.chat.ui.pinned

import android.view.Surface
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.PinnedMessages
import dev.kyralabs.pingogram.core.domain.model.isViewableImage
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageThreadRepository
import dev.kyralabs.pingogram.core.domain.repository.PinnedMessageRepository
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.PollRepository
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.navigation.PinnedMessagesRoute
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.AndroidChatLog
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatFiles
import dev.kyralabs.pingogram.feature.chat.ui.ChatLog
import dev.kyralabs.pingogram.feature.chat.ui.ChatPeople
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import dev.kyralabs.pingogram.feature.chat.ui.ChatRef
import dev.kyralabs.pingogram.feature.chat.ui.ChatTimeFormatter
import dev.kyralabs.pingogram.feature.chat.ui.ChatTransfers
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModel.Companion.LATEST_RELEASE_URL
import dev.kyralabs.pingogram.feature.chat.ui.MessageState
import dev.kyralabs.pingogram.feature.chat.ui.OverlayCopies
import dev.kyralabs.pingogram.feature.chat.ui.RepliedMessages
import dev.kyralabs.pingogram.feature.chat.ui.ReplyState
import dev.kyralabs.pingogram.feature.chat.ui.chatRef
import dev.kyralabs.pingogram.feature.chat.ui.openLocation
import dev.kyralabs.pingogram.feature.chat.ui.player.AudioPlayer
import dev.kyralabs.pingogram.feature.chat.ui.poll.ChatPolls
import dev.kyralabs.pingogram.feature.chat.ui.poll.PollVotersSheet
import dev.kyralabs.pingogram.feature.chat.ui.referencedChatIds
import dev.kyralabs.pingogram.feature.chat.ui.textOrCaption
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale
import javax.inject.Inject

/**
 * The pinned messages page of the route's chat (its forum topic or thread, if the route names one), as the conversation
 * shows its history (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page"): the newest pins first, older ones paged in
 * as the list asks, as the conversation's bubbles under their days ([PinnedItemMapper]), with the messages they reply
 * to ([RepliedMessages]), Telegram's total in the top bar, and searched on the device; the search and its words are
 * kept in the saved state.
 *
 * - **Pins** come from [PinnedMessageRepository.pinnedPages], the next older page on [PinnedPageEvent.LoadOlder], and
 *   follow every pin and unpin; a failed load is the page's error, which [PinnedPageEvent.Retry] loads again.
 * - **Jump to message** hands the message to the conversation below ([PinnedJumps]) and leaves
 * ([PinnedPageEffect.Leave]).
 * - **Copy** sends the message's text to the clipboard ([PinnedPageEffect.CopyText]).
 * - **A photo, video or GIF** tapped opens in the media viewer ([PinnedPageEffect.OpenMedia]); tapped spoilers show.
 * - **Documents** download and stop as the conversation's do ([ChatFiles], their states in [transfers]); a downloaded
 *   one opens in another app ([PinnedPageEffect.OpenFile]), a picture sent as a file in the media viewer.
 * - **Voice messages, songs and round videos** play on a player of the page's own ([ChatPlayback]), as in the
 *   conversation, into [PinnedPageUiState.playback]; they pause when the page stops ([PinnedPageEvent.Stopped]).
 * - **Names** open as in the conversation ([PinnedNames]): a sender's profile, a chat a message names, a mention and
 *   where a forward comes from ([PinnedPageEffect.OpenProfile], [PinnedPageEffect.OpenChat],
 *   [PinnedPageEffect.OpenMessage]); a forward from this chat jumps to its message. So do a message's thread of
 *   comments or replies ([PinnedPageEffect.OpenThread]), a location in a maps app and "Update Pingogram".
 * - **Polls** take votes, keep the answers checked in a poll with several answers until they are sent, and show who
 *   voted ([votersSheet]), as in the conversation ([ChatPolls]).
 * - **Unpin** where the user may (TDLib's `can_be_pinned` of the newest pin, [MessageActionRepository.properties]);
 * "Unpin
 *   all" asks first ([PinnedPageUiState.confirmUnpinAll]), for a whole chat only, as td_api.tl's `unpinAllChatMessages`
 *   is. Refusals are snackbars ([PinnedPageEffect.ShowError]).
 *
 * Mapped on [dispatcher], while the screen collects and 5 s after.
 */
@Suppress("LongParameterList") // The chat and where its pins come from and go, and the clock and formats tests replace.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PinnedMessagesViewModel internal constructor(
    private val chatId: Long,
    private val topic: MessageTopic?,
    private val savedState: SavedStateHandle,
    private val repository: PinnedMessageRepository,
    chatRepository: ChatRepository,
    userRepository: UserRepository,
    messageRepository: MessageRepository,
    fileRepository: FileRepository,
    audioPlayer: AudioPlayer,
    playbackSettings: PlaybackSettingsRepository,
    searchRepository: SearchRepository,
    threadRepository: MessageThreadRepository,
    pollRepository: PollRepository,
    private val actions: MessageActionRepository,
    private val jumps: PinnedJumps,
    private val clock: WallClock,
    private val timePatterns: TimePatterns,
    dispatcher: CoroutineDispatcher,
    private val locale: () -> Locale,
    log: ChatLog,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: PinnedMessageRepository,
        chatRepository: ChatRepository,
        userRepository: UserRepository,
        messageRepository: MessageRepository,
        fileRepository: FileRepository,
        audioPlayer: AudioPlayer,
        playbackSettings: PlaybackSettingsRepository,
        searchRepository: SearchRepository,
        threadRepository: MessageThreadRepository,
        pollRepository: PollRepository,
        actions: MessageActionRepository,
        jumps: PinnedJumps,
        clock: WallClock,
        timePatterns: TimePatterns,
        @Dispatcher(Default) dispatcher: CoroutineDispatcher,
    ) : this(
        savedStateHandle.toRoute<PinnedMessagesRoute>().chatId,
        savedStateHandle.toRoute<PinnedMessagesRoute>().topic,
        savedStateHandle,
        repository,
        chatRepository,
        userRepository,
        messageRepository,
        fileRepository,
        audioPlayer,
        playbackSettings,
        searchRepository,
        threadRepository,
        pollRepository,
        actions,
        jumps,
        clock,
        timePatterns,
        dispatcher,
        Locale::getDefault,
        AndroidChatLog,
    )

    private val effectChannel = Channel<PinnedPageEffect>(Channel.BUFFERED)

    /** One-off effects for the screen: leaving, the media viewer, another app, the clipboard, snackbars. */
    val effects: Flow<PinnedPageEffect> = effectChannel.receiveAsFlow()

    /** Each retry loads the pins again. */
    private val attempts = MutableStateFlow(0)

    private val confirmUnpinAll = MutableStateFlow(false)

    private var timeFormatter: ChatTimeFormatter? = null

    private val mapper = PinnedItemMapper()

    /** The messages the pins reply to, fetched where they are not pins themselves. */
    private val replies = RepliedMessages(chatId, messageRepository, viewModelScope)

    private val revealedSpoilers = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())

    /** The list's requests for the next older page. */
    private val olderRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The pins loaded last, newest first, for what looks a pin up by its id at once (a poll's vote). */
    @Volatile
    private var loadedPins: List<Message> = emptyList()

    /** The pins loaded, newest first, or why they could not be loaded; null while they load. */
    private val pins: Flow<Outcome<PinnedMessages>?> =
        attempts
            .flatMapLatest {
                repository
                    .pinnedPages(chatId, topic, olderRequests)
                    .map<_, Outcome<PinnedMessages>?> { it }
                    .onStart { emit(null) }
            }.onEach { pins ->
                loadedPins = pins.loaded
                pins?.getOrNull()?.let { replies.fetchMissing(it.history) }
            }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1)

    private val files =
        ChatFiles(fileRepository, viewModelScope) { effectChannel.trySend(PinnedPageEffect.ShowError(it)) }

    /**
     * How far the pins' files are downloaded, apart from [uiState] so that their ticks recompose only the bubbles they
     * belong to (`docs/PERFORMANCE.md`); pins are sent messages, so none uploads. Followed while the screen reads them.
     */
    internal val transfers =
        ChatTransfers(
            fileStates =
                files
                    .statesOf(pins.map { ChatHistory(it.loaded.toImmutableList(), reachedStart = true) })
                    .flowOn(dispatcher)
                    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), persistentMapOf()),
            uploads = ChatTransfers.None.uploads,
        )

    private val playback =
        ChatPlayback(
            player = audioPlayer,
            files = fileRepository,
            settings = playbackSettings,
            scope = viewModelScope,
            history = { pins.first().loaded.let { ChatHistory(it.toImmutableList(), reachedStart = true) } },
            onError = { effectChannel.trySend(PinnedPageEffect.ShowError(it)) },
            onPlaybackFailed = { effectChannel.trySend(PinnedPageEffect.PlaybackFailed) },
            log = log,
        )

    /** Where the round video message playing shows its picture: the surface its bubble draws; null when it has none. */
    var videoNoteSurface: Surface? by playback::videoSurface

    init {
        addCloseable { playback.release() }
    }

    private val names =
        PinnedNames(chatId, searchRepository, threadRepository, viewModelScope, ::jump) { effectChannel.trySend(it) }

    private val polls =
        ChatPolls(
            chatId = chatId,
            repository = pollRepository,
            users = userRepository,
            chats = chatRepository,
            history = pins.map { ChatHistory(it.loaded.toImmutableList(), reachedStart = true) },
            messageOf = { id -> loadedPins.firstOrNull { it.id == id } },
            savedState = savedState,
            scope = viewModelScope,
            onEffect = { effect -> effect.toPinnedEffect()?.let(effectChannel::trySend) },
        )

    /** Who voted for each answer of a public poll; null while the sheet is closed. Kept out of [uiState]. */
    val votersSheet: StateFlow<PollVotersSheet?> get() = polls.votersSheet

    /** The polls' choices copied into their bubbles, kept from one state to the next. */
    private val pollCopies = OverlayCopies()

    /** Whether the user may unpin the chat's messages, asked of TDLib for the newest pin. */
    private val canUnpin: Flow<Boolean> =
        pins
            .map { it.loaded.firstOrNull()?.id }
            .distinctUntilChanged()
            .mapLatest { id -> id != null && actions.properties(chatId, id).getOrNull()?.canBePinned == true }
            .onStart { emit(false) }

    /**
     * The chats the pins name besides this one, by id: senders (a linked channel, whose posts its discussion group
     * shows as the channel's), the origins of forwards and the senders of replied messages.
     */
    private val referencedChats: Flow<Map<Long, ChatRef>> =
        combine(pins, replies.state) { pins, replies ->
            referencedChatIds(chatId, ChatHistory(pins.loaded.toImmutableList(), reachedStart = true), replies)
        }.distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(ids.map(chatRepository::chatRef)) { refs -> refs.filterNotNull().associateBy { it.id } }
                }
            }

    private val people: Flow<ChatPeople> =
        combine(
            userRepository.profiles,
            userRepository.myUserId,
            referencedChats,
        ) { users, myUserId, chats -> ChatPeople(users, myUserId, chats) }

    private val search: Flow<Search> =
        combine(savedState.getStateFlow(KEY_SEARCHING, false), savedState.getStateFlow(KEY_QUERY, ""), ::Search)

    val uiState: StateFlow<PinnedPageUiState> =
        combine(
            combine(
                pins,
                chatRepository.chat(chatId).filterNotNull(),
                people,
                replies.state,
                revealedSpoilers,
                ::Sources,
            ),
            search,
            canUnpin,
            confirmUnpinAll,
            clock.minutes,
        ) { sources, search, canUnpin, confirm, now ->
            state(sources, search, canUnpin, confirm, now)
        }.flowOn(dispatcher)
            // After the mapping, so the player's changes do not map the pins again.
            .combine(playback.state) { state, playback -> state.copy(playback = playback) }
            .combine(polls.choices) { state, choices -> state.withPollChoices(choices, pollCopies) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PinnedPageUiState())

    fun onEvent(event: PinnedPageEvent) {
        when (event) {
            PinnedPageEvent.OpenSearch -> {
                savedState[KEY_SEARCHING] = true
            }

            PinnedPageEvent.CloseSearch -> {
                closeSearch()
            }

            is PinnedPageEvent.Search -> {
                savedState[KEY_QUERY] = event.query
            }

            is PinnedPageEvent.Jump -> {
                jump(event.messageId)
            }

            is PinnedPageEvent.OpenMedia -> {
                effectChannel.trySend(PinnedPageEffect.OpenMedia(chatId, event.messageId))
            }

            is PinnedPageEvent.RevealSpoilers -> {
                revealedSpoilers.update { it.adding(event.messageId) }
            }

            is PinnedPageEvent.DownloadFile -> {
                files.download(event.fileId)
            }

            is PinnedPageEvent.CancelDownload -> {
                files.cancelDownload(event.fileId)
            }

            is PinnedPageEvent.OpenFile -> {
                openFile(event.messageId, event.fileId)
            }

            is PinnedPageEvent.PlayPause -> {
                playback.playPause(event.messageId)
            }

            is PinnedPageEvent.Seek -> {
                playback.seek(event.messageId, event.fraction)
            }

            PinnedPageEvent.ChangePlaybackSpeed -> {
                playback.changeSpeed()
            }

            PinnedPageEvent.Stopped -> {
                playback.pause()
            }

            is PinnedPageEvent.OpenProfile -> {
                names.openProfile(event.userId)
            }

            is PinnedPageEvent.OpenChat -> {
                names.openChat(event.chatId)
            }

            is PinnedPageEvent.OpenMention -> {
                names.openMention(event.target)
            }

            is PinnedPageEvent.OpenForwardSource -> {
                names.openForwardSource(event.source)
            }

            is PinnedPageEvent.OpenThread -> {
                names.openThread(event.messageId)
            }

            is PinnedPageEvent.OpenLocation -> {
                val pin = loadedPins.firstOrNull { it.id == event.messageId }
                pin?.content?.openLocation()?.let { effectChannel.trySend(PinnedPageEffect.OpenLocation(it)) }
            }

            PinnedPageEvent.OpenUpdatePage -> {
                effectChannel.trySend(PinnedPageEffect.OpenUrl(LATEST_RELEASE_URL))
            }

            is PinnedPageEvent.Poll -> {
                polls.onEvent(event.event)
            }

            is PinnedPageEvent.Copy -> {
                copy(event.messageId)
            }

            is PinnedPageEvent.Unpin -> {
                unpin(event.messageId)
            }

            PinnedPageEvent.UnpinAll -> {
                confirmUnpinAll.value = true
            }

            PinnedPageEvent.DismissUnpinAll -> {
                confirmUnpinAll.value = false
            }

            PinnedPageEvent.ConfirmUnpinAll -> {
                unpinAll()
            }

            PinnedPageEvent.LoadOlder -> {
                olderRequests.tryEmit(Unit)
            }

            PinnedPageEvent.Retry -> {
                attempts.value++
            }
        }
    }

    private fun closeSearch() {
        savedState[KEY_SEARCHING] = false
        savedState[KEY_QUERY] = ""
    }

    private fun jump(messageId: Long) {
        jumps.request(chatId, topic, messageId)
        effectChannel.trySend(PinnedPageEffect.Leave)
    }

    private fun copy(messageId: Long) {
        viewModelScope.launch {
            val message = pins.first().loaded.firstOrNull { it.id == messageId } ?: return@launch
            effectChannel.trySend(PinnedPageEffect.CopyText(message.content.textOrCaption.text))
        }
    }

    /**
     * Opens the downloaded document [fileId] of pin [messageId] in another app, a picture sent as a file in the media
     * viewer; nothing while it is not on the device. Protected chats' documents open too, as in the conversation.
     */
    private fun openFile(
        messageId: Long,
        fileId: Int,
    ) {
        viewModelScope.launch {
            val message = pins.first().loaded.firstOrNull { it.id == messageId } ?: return@launch
            val document = (message.content as? MessageContent.Document)?.document?.takeIf { it.file.id == fileId }
            val path = (transfers.fileStates.value[fileId] as? FileState.Downloaded)?.path
            val effect =
                when {
                    document == null || path == null -> null
                    document.isViewableImage -> PinnedPageEffect.OpenMedia(chatId, messageId)
                    else -> PinnedPageEffect.OpenFile(ChatEffect.OpenFile(path, document.mimeType.ifBlank { null }))
                }
            effect?.let(effectChannel::trySend)
        }
    }

    private fun unpin(messageId: Long) {
        viewModelScope.launch {
            val unpinned = actions.unpin(chatId, messageId)
            if (unpinned is Outcome.Failure) effectChannel.trySend(PinnedPageEffect.ShowError(unpinned.error))
        }
    }

    private fun unpinAll() {
        confirmUnpinAll.value = false
        viewModelScope.launch {
            when (val unpinned = repository.unpinAll(chatId)) {
                is Outcome.Success -> effectChannel.trySend(PinnedPageEffect.UnpinnedAll)
                is Outcome.Failure -> effectChannel.trySend(PinnedPageEffect.ShowError(unpinned.error))
            }
        }
    }

    /** Runs on the dispatcher: the count and the bubbles. */
    private fun state(
        sources: Sources,
        search: Search,
        canUnpin: Boolean,
        confirm: Boolean,
        now: Instant,
    ): PinnedPageUiState {
        val loaded = sources.pins?.getOrNull()
        val query = search.query.takeIf { search.searching }.orEmpty()
        val content =
            when (val pins = sources.pins) {
                null -> {
                    PinnedPageContent.Loading
                }

                is Outcome.Failure -> {
                    PinnedPageContent.Error(pins.error)
                }

                is Outcome.Success -> {
                    val shown = pins.value.messages.filter { it.matches(query) }
                    if (shown.isEmpty()) {
                        PinnedPageContent.Empty(filtered = pins.value.messages.isNotEmpty())
                    } else {
                        PinnedPageContent.Content(mapper.map(sources.itemSources(shown, now)))
                    }
                }
            }
        return PinnedPageUiState(
            chatTitle = sources.chat.title,
            total = loaded?.totalCount ?: 0,
            reachedOldest = loaded?.reachedOldest ?: true,
            searching = search.searching,
            query = search.query,
            content = content,
            canUnpin = canUnpin,
            confirmUnpinAll = confirm,
            canCopy = !sources.chat.hasProtectedContent,
        )
    }

    private fun Sources.itemSources(
        shown: List<Message>,
        now: Instant,
    ): PinnedSources {
        val history = ChatHistory(shown.toImmutableList(), reachedStart = true)
        return PinnedSources(chat, MessageState(history, this.replies, this.revealedSpoilers), people, now, formatter())
    }

    /** The formatter for the current time zone, language and clock setting, which can change while the app runs. */
    private fun formatter(): ChatTimeFormatter {
        val zone = clock.zone()
        val locale = locale()
        val is24HourClock = timePatterns.is24HourClock()
        return timeFormatter?.takeIf { it.isFor(zone, locale, is24HourClock) }
            ?: ChatTimeFormatter(zone, locale, is24HourClock, timePatterns).also { timeFormatter = it }
    }

    /** The pins, what they name and reply to, and their spoilers shown. */
    private class Sources(
        val pins: Outcome<PinnedMessages>?,
        val chat: Chat,
        val people: ChatPeople,
        val replies: Map<Long, ReplyState>,
        val revealedSpoilers: Set<Long>,
    )

    /** Whether the search is open, and its words. */
    private data class Search(
        val searching: Boolean,
        val query: String,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val KEY_SEARCHING = "pinned.searching"
        const val KEY_QUERY = "pinned.query"
    }
}

/** The pins loaded, newest first; none while they load or after a failure. */
private val Outcome<PinnedMessages>?.loaded: List<Message>
    get() = this?.getOrNull()?.messages.orEmpty()

/** The pins as a history, for what the conversation's helpers look through. */
private val PinnedMessages.history: ChatHistory
    get() = ChatHistory(messages, reachedStart = true)
