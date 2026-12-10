package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.result.DomainError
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
import dev.kyralabs.pingogram.core.domain.repository.PinnedMessageRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.navigation.PinnedMessagesRoute
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatFiles
import dev.kyralabs.pingogram.feature.chat.ui.ChatPeople
import dev.kyralabs.pingogram.feature.chat.ui.ChatRef
import dev.kyralabs.pingogram.feature.chat.ui.ChatTimeFormatter
import dev.kyralabs.pingogram.feature.chat.ui.ChatTransfers
import dev.kyralabs.pingogram.feature.chat.ui.MessageState
import dev.kyralabs.pingogram.feature.chat.ui.RepliedMessages
import dev.kyralabs.pingogram.feature.chat.ui.ReplyState
import dev.kyralabs.pingogram.feature.chat.ui.chatRef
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
    private val actions: MessageActionRepository,
    private val jumps: PinnedJumps,
    private val clock: WallClock,
    private val timePatterns: TimePatterns,
    dispatcher: CoroutineDispatcher,
    private val locale: () -> Locale,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: PinnedMessageRepository,
        chatRepository: ChatRepository,
        userRepository: UserRepository,
        messageRepository: MessageRepository,
        fileRepository: FileRepository,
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
        actions,
        jumps,
        clock,
        timePatterns,
        dispatcher,
        Locale::getDefault,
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

    /** The pins loaded, newest first, or why they could not be loaded; null while they load. */
    private val pins: Flow<Outcome<PinnedMessages>?> =
        attempts
            .flatMapLatest {
                repository
                    .pinnedPages(chatId, topic, olderRequests)
                    .map<_, Outcome<PinnedMessages>?> { it }
                    .onStart { emit(null) }
            }.onEach { pins -> pins?.getOrNull()?.let { replies.fetchMissing(it.history) } }
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1)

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
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PinnedPageUiState())

    fun onEvent(event: PinnedPageEvent) {
        when (event) {
            PinnedPageEvent.OpenSearch -> savedState[KEY_SEARCHING] = true
            PinnedPageEvent.CloseSearch -> closeSearch()
            is PinnedPageEvent.Search -> savedState[KEY_QUERY] = event.query
            is PinnedPageEvent.Jump -> jump(event.messageId)
            is PinnedPageEvent.OpenMedia -> effectChannel.trySend(PinnedPageEffect.OpenMedia(chatId, event.messageId))
            is PinnedPageEvent.RevealSpoilers -> revealedSpoilers.update { it.adding(event.messageId) }
            is PinnedPageEvent.DownloadFile -> files.download(event.fileId)
            is PinnedPageEvent.CancelDownload -> files.cancelDownload(event.fileId)
            is PinnedPageEvent.OpenFile -> openFile(event.messageId, event.fileId)
            is PinnedPageEvent.Copy -> copy(event.messageId)
            is PinnedPageEvent.Unpin -> unpin(event.messageId)
            PinnedPageEvent.UnpinAll -> confirmUnpinAll.value = true
            PinnedPageEvent.DismissUnpinAll -> confirmUnpinAll.value = false
            PinnedPageEvent.ConfirmUnpinAll -> unpinAll()
            PinnedPageEvent.LoadOlder -> olderRequests.tryEmit(Unit)
            PinnedPageEvent.Retry -> attempts.value++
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

/** The forum topic or message thread a [PinnedMessagesRoute] names; null for the whole chat. */
internal val PinnedMessagesRoute.topic: MessageTopic?
    get() =
        topicId?.let(MessageTopic::Forum)
            ?: threadId?.let(MessageTopic::Thread)
            ?: savedTopicId?.let(MessageTopic::SavedMessages)
            ?: directTopicId?.let(MessageTopic::DirectMessages)

/** The page of the pinned messages of chat [chatId]'s conversation of this topic (the whole chat for none). */
internal fun MessageTopic?.pinnedMessagesRoute(chatId: Long): PinnedMessagesRoute =
    PinnedMessagesRoute(
        chatId = chatId,
        topicId = (this as? MessageTopic.Forum)?.topicId,
        threadId = (this as? MessageTopic.Thread)?.threadId,
        savedTopicId = (this as? MessageTopic.SavedMessages)?.topicId,
        directTopicId = (this as? MessageTopic.DirectMessages)?.topicId,
    )

/** What the user does on the pinned messages page. */
sealed interface PinnedPageEvent {
    data object OpenSearch : PinnedPageEvent

    /** Back or the search's close: the search and its words go. */
    data object CloseSearch : PinnedPageEvent

    data class Search(
        val query: String,
    ) : PinnedPageEvent

    data class Jump(
        val messageId: Long,
    ) : PinnedPageEvent

    /** The photo, video or GIF of message [messageId] was tapped: it opens in the media viewer. */
    data class OpenMedia(
        val messageId: Long,
    ) : PinnedPageEvent

    /** A hidden spoiler of message [messageId] was tapped: every spoiler of its text shows. */
    data class RevealSpoilers(
        val messageId: Long,
    ) : PinnedPageEvent

    /** Download the file [fileId] of a pinned document. */
    data class DownloadFile(
        val fileId: Int,
    ) : PinnedPageEvent

    /** Stop downloading the file [fileId]; what was downloaded stays. */
    data class CancelDownload(
        val fileId: Int,
    ) : PinnedPageEvent

    /** The downloaded document [fileId] of pin [messageId] was tapped, to open it. */
    data class OpenFile(
        val messageId: Long,
        val fileId: Int,
    ) : PinnedPageEvent

    data class Copy(
        val messageId: Long,
    ) : PinnedPageEvent

    data class Unpin(
        val messageId: Long,
    ) : PinnedPageEvent

    /** "Unpin all" in the top bar's menu: asks first. */
    data object UnpinAll : PinnedPageEvent

    data object ConfirmUnpinAll : PinnedPageEvent

    data object DismissUnpinAll : PinnedPageEvent

    /** The oldest pin loaded came near the list's top: the next older page loads, if there is one. */
    data object LoadOlder : PinnedPageEvent

    data object Retry : PinnedPageEvent
}

/** One-off effects of the pinned messages page. */
sealed interface PinnedPageEffect {
    /** The page leaves, back to the conversation, which shows the message jumped to. */
    data object Leave : PinnedPageEffect

    data class CopyText(
        val text: String,
    ) : PinnedPageEffect {
        override fun toString() = "CopyText(…)"
    }

    /** Open the photo, video or GIF of message [messageId] of chat [chatId] in the media viewer, above the page. */
    data class OpenMedia(
        val chatId: Long,
        val messageId: Long,
    ) : PinnedPageEffect

    /** Open a downloaded document in another app ([open]); a snackbar if no app takes it. */
    data class OpenFile(
        val open: ChatEffect.OpenFile,
    ) : PinnedPageEffect

    data object UnpinnedAll : PinnedPageEffect

    data class ShowError(
        val error: DomainError,
    ) : PinnedPageEffect
}

/** The pins loaded, newest first; none while they load or after a failure. */
private val Outcome<PinnedMessages>?.loaded: List<Message>
    get() = this?.getOrNull()?.messages.orEmpty()

/** The pins as a history, for what the conversation's helpers look through. */
private val PinnedMessages.history: ChatHistory
    get() = ChatHistory(messages, reachedStart = true)
