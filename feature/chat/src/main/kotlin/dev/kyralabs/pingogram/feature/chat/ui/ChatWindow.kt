package dev.kyralabs.pingogram.feature.chat.ui

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Which messages of chat [chatId] the conversation shows, where its list shows them ([ListAnchor]) and how far pages
 * have loaded ([state]), for [ChatViewModel]. Everything runs in [scope] on the main thread; [onEffect] gets the errors
 * and the messages that are gone.
 *
 * - **Opening** ([open]): once the chat is known ([chat]), the messages it opens at load: around the message search
 *   found ([initialMessageId]), else around the first unread message (`lastReadInboxMessageId`, when anything is
 *   unread), else where the user left the conversation in this process ([place]), else, in a thread never read
 *   ([threadId]), its start, else the newest page ([MessageRepository.loadAround], [MessageRepository.loadNewest]);
 *   nothing loads when the history in memory holds them. Until then [WindowState.shown] is null, so the conversation
 *   never shows the newest messages first and then jumps. After process death ([KEY_ANCHOR] saved) it opens around the
 *   newest message the list last showed ([KEY_SHOWN_MESSAGE]), without highlight. Where the user left it, that message
 *   is at the bottom, scrolled as far as they left it ([ListPlace]). The unread divider is fixed first
 *   ([KEY_UNREAD_AFTER]), where it stays while the screen lives; a thread never read has none, as all of it is new.
 * - **Paging**: older pages load for as long as the screen reports that the oldest message is near
 *   ([onNearOldestChanged]), one at a time, until the start; newer ones while the newest loaded message is near
 *   ([onNearNewestChanged]) and the history does not reach the chat's newest message. After a page the next one waits
 *   until the list has laid that page out ([WindowEnd]): pages that came faster than the list draws would push the
 *   messages on screen out of the history, which drops the ones at its other end. A failure shows; nothing is retried
 *   by itself: [retry], or the end coming near again, tries again.
 * - **Jumps**: [showMessage] anchors a loaded message at once, and loads the messages around one far back first, as
 *   the older pages' indicator shows; [ChatEffect.MessageUnavailable] when it no longer exists. [showNewest] loads the
 *   newest page in place of the loaded one. A new jump, or leaving the screen, cancels the one still loading. While a
 *   jump loads, the old messages stay, also once the new ones are in the repository ([WindowState.replacing]); these
 *   and the anchor show in one state ([ShownWindow]), so the list never draws them where the old ones were.
 * - **Loading again** ([messages]): the messages can go from memory while the screen is out of sight. Back on screen,
 *   what it showed stays there while the messages the list was at load again, and the list does not move.
 *
 * [history] is the view model's history, [content] what the screen shows now; [place] where the list is, which the
 * view model keeps up to date.
 */
@Suppress("LongParameterList") // What it reads and changes, from the view model.
internal class ChatWindow(
    private val chatId: Long,
    private val repository: MessageRepository,
    private val savedState: SavedStateHandle,
    private val scope: CoroutineScope,
    private val chat: Flow<Chat>,
    private val history: Flow<ChatHistory>,
    private val content: () -> ChatContent,
    private val initialMessageId: Long?,
    private val threadId: Long?,
    val place: ChatPlaces.Place,
    private val onEffect: (ChatEffect) -> Unit,
) {
    private val mutableState = MutableStateFlow(WindowState())

    /** The messages shown and how far pages have loaded. */
    val state: StateFlow<WindowState> = mutableState.asStateFlow()

    /** The oldest message, where older pages load. */
    private val oldest = WindowEnd()

    /** The newest loaded message, where newer pages load. */
    private val newest = WindowEnd()

    /** Loading the messages the conversation opens at. */
    private var opening: Job? = null

    /** The jump loading its messages. */
    private var jump: Job? = null

    /** The newest messages on the device, while the server is asked for those the conversation opens at. */
    val preview =
        OpeningPreview(chatId, repository, mutableState) { showLoaded(AnchorTarget.Newest, Preview.Untouched) }

    /** What the list shows, kept there when it goes from memory. */
    val messages =
        ShownMessages(
            chatId = chatId,
            repository = repository,
            scope = scope,
            state = mutableState,
            loadAnchor = {
                val target =
                    mutableState.value.shown
                        ?.anchor
                        ?.target ?: AnchorTarget.Newest
                repository.loadFor(chatId, target, savedState[KEY_UNREAD_AFTER] ?: NO_UNREAD_DIVIDER, threadId)
            },
            showAt = ::showLoaded,
        )

    /**
     * Loads the messages the conversation opens at, and shows them with their anchor, unless a jump asked for first
     * showed its message; again after a failure, or in place of an opening that still waits.
     */
    fun open() {
        opening?.cancel()
        mutableState.update { it.copy(openError = null) }
        opening =
            scope.launch {
                val chat = chat.first()
                // Told by the last read message: the unread count is whatever the server says with the thread.
                val neverRead = threadId != null && chat.lastReadInboxMessageId == 0L
                val unreadAfter =
                    savedState.get<Long>(KEY_UNREAD_AFTER)
                        ?: (if (neverRead) NO_UNREAD_DIVIDER else chat.unreadAfterId())
                            .also { savedState[KEY_UNREAD_AFTER] = it }
                // A jump asked for before the conversation opened (the pinned messages page's, when the conversation's
                // view model was cleared while the page showed) is where it opens; the opening follows only a failed
                // one.
                jump?.join()
                val isPreview = mutableState.value.preview.isWaiting
                if (mutableState.value.shown != null && !isPreview) return@launch
                val restored = place.restored?.takeIf { KEY_ANCHOR in savedState }
                // Left at the very bottom, it opens at the newest message, whatever came since.
                val left = place.left?.takeIf { it.isAbove(chat.lastMessage?.id ?: Long.MAX_VALUE) }
                val target = openTarget(restored, initialMessageId, unreadAfter, left, neverRead)
                val result =
                    if (mutableState.value.preview == Preview.Kept) {
                        repository.loadOlder(chatId)
                    } else {
                        startReplacing()
                        preview.during(target) { repository.loadFor(chatId, target, unreadAfter, threadId) }
                    }
                // A found message that is gone says so; one the list showed before process death does not.
                val foundMessage = target is AnchorTarget.Message && target.highlight
                when {
                    result is Outcome.Failure -> {
                        mutableState.update { it.copy(openError = result.error) }
                    }

                    mutableState.value.preview == Preview.Kept -> {
                        val kept = preview.onAnswered()
                        if (oldest.pageEnded(kept, hasMore = !kept.reachedStart)) loadOlderPage()
                    }

                    else -> {
                        showLoaded(target, Preview.None, unavailable = foundMessage)
                    }
                }
            }
    }

    /**
     * The oldest message coming near loads the next page, also after a failure, as does the list having laid out the
     * page before; once at the start nothing. [loadId] is the last load in what the list laid out.
     */
    fun onNearOldestChanged(
        nearOldest: Boolean,
        loadId: Long,
    ) {
        val loads = oldest.reported(nearOldest, loadId, hasFailed = mutableState.value.olderError != null)
        val reachedStart = (content() as? ChatContent.Content)?.reachedStart == true
        when {
            !loads -> Unit

            // The page follows once the list has laid out the messages loaded again.
            mutableState.value.isGone -> messages.reload()

            !reachedStart -> loadOlderPage()
        }
    }

    /** The newest loaded message, as [onNearOldestChanged] for the oldest; nothing loads at the end. */
    fun onNearNewestChanged(
        nearNewest: Boolean,
        loadId: Long,
    ) {
        val loads = newest.reported(nearNewest, loadId, hasFailed = mutableState.value.newerError != null)
        val content = content() as? ChatContent.Content
        when {
            !loads -> Unit
            mutableState.value.isGone -> messages.reload()
            content != null && !content.reachedEnd -> loadNewerPage()
        }
    }

    /**
     * Shows message [messageId] with a new anchor: at once when it is loaded; [ChatEffect.MessageUnavailable] when it
     * is not but lies among the loaded messages, which are consecutive, so it was deleted; otherwise after loading the
     * messages around it ([MessageRepository.loadAround]) with the older pages' indicator, and the error if that fails.
     */
    fun showMessage(messageId: Long) {
        startJump { job ->
            val loaded = history.first().messages
            val isLoaded = loaded.findById(messageId) != null
            when {
                isLoaded && !mutableState.value.isGone -> {
                    showLoaded(AnchorTarget.Message(messageId))
                }

                !isLoaded && loaded.isNotEmpty() && messageId in loaded.last().id..loaded.first().id -> {
                    onEffect(ChatEffect.MessageUnavailable)
                }

                else -> {
                    startReplacing()
                    mutableState.update { it.copy(isFindingMessage = true) }
                    val result =
                        try {
                            repository.loadAround(chatId, messageId)
                        } finally {
                            if (jump === job) mutableState.update { it.copy(isFindingMessage = false) }
                        }
                    when (result) {
                        is Outcome.Failure -> onEffect(ChatEffect.ShowError(result.error))
                        is Outcome.Success -> showLoaded(AnchorTarget.Message(messageId), unavailable = true)
                    }
                }
            }
        }
    }

    /**
     * Shows the chat's newest message: loads the newest page in place of the loaded messages, if they do not reach it,
     * with the newer pages' indicator, and anchors the list there.
     */
    fun showNewest() {
        startJump { job ->
            startReplacing()
            mutableState.update { it.copy(isFindingNewest = true) }
            val result =
                try {
                    repository.loadNewest(chatId)
                } finally {
                    if (jump === job) mutableState.update { it.copy(isFindingNewest = false) }
                }
            when (result) {
                is Outcome.Failure -> onEffect(ChatEffect.ShowError(result.error))
                is Outcome.Success -> showLoaded(AnchorTarget.Newest)
            }
        }
    }

    /**
     * Opens again if that failed or still waits, as do the messages on screen that load again; else loads the pages
     * that failed.
     */
    fun retry() {
        val state = mutableState.value
        when {
            state.shown == null || state.preview.isWaiting -> {
                open()
            }

            state.isGone -> {
                messages.retry()
            }

            else -> {
                if (state.olderError != null) loadOlderPage()
                if (state.newerError != null) loadNewerPage()
            }
        }
    }

    /**
     * The opening or jump that calls this loads messages in place of those shown: until it shows them ([showLoaded]),
     * or ends otherwise, failed or cancelled, the conversation keeps what it shows ([WindowState.replacing]).
     */
    private suspend fun startReplacing() {
        val job = currentCoroutineContext().job
        mutableState.update { it.copy(replacing = it.replacing + job) }
        job.invokeOnCompletion { mutableState.update { it.copy(replacing = it.replacing - job) } }
    }

    /**
     * Shows the history as the repository holds it now, with a new anchor to [target]: in one state, whichever path
     * the history then takes to the view model ([ShownWindow]). [ChatEffect.MessageUnavailable] if [target] is a
     * message the history does not hold and [unavailable]. [preview] tells whether they stand in for others
     * ([OpeningPreview]); null for a move of the list, which changes that only with other messages.
     */
    private suspend fun showLoaded(
        target: AnchorTarget,
        preview: Preview? = null,
        unavailable: Boolean = false,
    ) {
        val loaded = repository.history(chatId).first()
        messages.onAnchored()
        val anchor = ListAnchor(id = (savedState.get<Int>(KEY_ANCHOR) ?: 0) + 1, target = target)
        savedState[KEY_ANCHOR] = anchor.id
        // The opening or jump whose messages these are; not one that still waits while the preview shows.
        val job = currentCoroutineContext().job
        mutableState.update {
            // What was on screen until now did not count as read, and does not as this comes.
            val readFrom = if (it.preview.isWaiting) loaded.loadId else it.readFrom
            val isSameWindow = it.shown?.snapshot?.windowId == loaded.windowId
            val next = preview ?: if (isSameWindow) it.preview else Preview.None
            it.copy(
                shown = ShownWindow(anchor, loaded),
                replacing = it.replacing - job,
                openError = it.openError.takeIf { next.isWaiting },
                preview = next,
                readFrom = readFrom,
            )
        }
        if (unavailable && target is AnchorTarget.Message && loaded.messages.findById(target.messageId) == null) {
            onEffect(ChatEffect.MessageUnavailable)
        }
    }

    /**
     * Runs [block] as the jump, replacing one still running, whose indicator goes. Started lazily, so [jump] names it
     * before it runs: a replaced jump, ending as it is cancelled, then leaves the indicators to this one.
     */
    private fun startJump(block: suspend (Job) -> Unit) {
        jump?.cancel()
        preview.onTouched()
        mutableState.update { it.copy(isFindingMessage = false, isFindingNewest = false) }
        val started = scope.launch(start = CoroutineStart.LAZY) { block(coroutineContext.job) }
        jump = started
        started.start()
    }

    /**
     * Loads the page before the oldest loaded message; nothing while one loads. A page that succeeds while the screen
     * still shows the oldest message leads to the next one, once the list has laid it out ([WindowEnd]), until the
     * start; a failed page waits for [retry] or the oldest message coming near again.
     */
    private fun loadOlderPage() {
        val state = mutableState.value
        if (state.isLoading || state.preview.isWaiting) return
        mutableState.update { it.copy(isLoading = true, olderPageError = null) }
        scope.launch {
            val result = repository.loadOlder(chatId)
            // The repository has applied the page by now; a fresh look tells whether it reached the start.
            val loaded = if (result is Outcome.Success) repository.history(chatId).first() else null
            mutableState.update { it.copy(isLoading = false, olderPageError = (result as? Outcome.Failure)?.error) }
            if (oldest.pageEnded(loaded, hasMore = loaded?.reachedStart == false)) loadOlderPage()
        }
    }

    /** Loads the page after the newest loaded message, as [loadOlderPage] does before the oldest, until the end. */
    private fun loadNewerPage() {
        val state = mutableState.value
        if (state.isLoadingNewer) return
        mutableState.update { it.copy(isLoadingNewer = true, newerPageError = null) }
        scope.launch {
            val result = repository.loadNewer(chatId)
            val loaded = if (result is Outcome.Success) repository.history(chatId).first() else null
            mutableState.update {
                it.copy(isLoadingNewer = false, newerPageError = (result as? Outcome.Failure)?.error)
            }
            if (newest.pageEnded(loaded, hasMore = loaded?.reachedEnd == false)) loadNewerPage()
        }
    }

    companion object {
        /** The last message read when the chat was first shown ([NO_UNREAD_DIVIDER] if nothing was unread). */
        const val KEY_UNREAD_AFTER = "chat.unreadAfterId"

        /** The id of the latest [ListAnchor], which the list keeps too, so neither moves it again after restoring. */
        const val KEY_ANCHOR = "chat.anchor"

        /** The newest message the list showed, which the conversation opens around after process death. */
        const val KEY_SHOWN_MESSAGE = "chat.shownMessage"

        /** How far that message was scrolled, and its height ([EntryScroll]). */
        const val KEY_SHOWN_SCROLL = "chat.shownScroll"
    }
}

/**
 * One end of the loaded messages, where pages load: whether the list is near it, as it last [reported], and whether a
 * page is due. One is due as the end comes near, and after a page that ended while the list still was: that one waits
 * until the list has laid the ended page out, and loads wherever the list is by then, a page ahead of it.
 */
private class WindowEnd {
    private var isNear = false

    /** The last load in what the list laid out, as it last reported, and in the last page here. */
    private var laidOut = 0L
    private var lastPage = 0L

    private var isDue = false

    /**
     * The list [near] this end, or not, with load [loadId] laid out; true if a page loads now. With the last page
     * failed ([hasFailed]), only the end coming near loads it again.
     */
    fun reported(
        near: Boolean,
        loadId: Long,
        hasFailed: Boolean,
    ): Boolean {
        val comesNear = near && !isNear
        isNear = near
        laidOut = loadId
        isDue = isDue || comesNear || (near && !hasFailed)
        return takeDue()
    }

    /** A page here ended with the history [loaded], null if it failed; true if the next one loads now. */
    fun pageEnded(
        loaded: ChatHistory?,
        hasMore: Boolean,
    ): Boolean {
        if (loaded != null) lastPage = loaded.loadId
        isDue = isNear && hasMore
        return takeDue()
    }

    private fun takeDue(): Boolean {
        val loads = isDue && laidOut >= lastPage
        if (loads) isDue = false
        return loads
    }
}

/**
 * The messages shown ([shown], null until the conversation opened at them, or [openError] if that failed), how far
 * older ([isLoading], [olderPageError]) and newer ([isLoadingNewer], [newerPageError]) pages have loaded, whether the
 * messages around a tapped quote's message ([isFindingMessage]) or the newest ones ([isFindingNewest]) load, and
 * whether those on screen load again ([isReloading]). If that failed ([reloadError]), both ends say so. While the
 * messages shown only stand in ([preview]), the older end tells how the opening goes.
 *
 * @property replacing the opening and the jump that load messages in place of those shown, each from before its load
 *   until its messages show with their anchor, or it ends without them ([ShownMessages.following]).
 * @property readFrom the load from which on the messages on screen count as read ([countsAsRead]).
 */
internal data class WindowState(
    val isLoading: Boolean = false,
    val olderPageError: DomainError? = null,
    val isFindingMessage: Boolean = false,
    val isLoadingNewer: Boolean = false,
    val newerPageError: DomainError? = null,
    val isFindingNewest: Boolean = false,
    val shown: ShownWindow? = null,
    val replacing: Set<Job> = emptySet(),
    val openError: DomainError? = null,
    val isReloading: Boolean = false,
    val reloadError: DomainError? = null,
    val preview: Preview = Preview.None,
    val readFrom: Long = 0,
) {
    val olderError: DomainError? get() = olderPageError ?: reloadError ?: openError.takeIf { preview.isWaiting }
    val newerError: DomainError? get() = newerPageError ?: reloadError

    /** Older messages are on their way: a page, or those the conversation opens at or jumps to. */
    val isLoadingOlder: Boolean
        get() = isLoading || isFindingMessage || (preview.isWaiting && openError == null)

    /**
     * Whether the user has read what the list showed with load [loadId] laid out: not what only stands in while the
     * server is asked, also not as the list still shows it when the answer has come.
     */
    fun countsAsRead(loadId: Long): Boolean = !preview.isWaiting && loadId >= readFrom

    /** Whether where the list was with load [loadId] laid out is where the user was: not where only the app put it. */
    fun isPlaceOfUser(loadId: Long): Boolean = preview == Preview.Kept || countsAsRead(loadId)

    /** The messages on screen are gone from memory ([ShownMessages]): a page would load beside nothing. */
    val isGone: Boolean get() = isReloading || reloadError != null

    /** [live], or what [shown] took from the repository while [live] comes from before that ([ShownWindow]). */
    fun historyFor(live: ChatHistory): ChatHistory = shown?.snapshot?.takeIf { live.windowId < it.windowId } ?: live
}

/**
 * The messages the conversation shows and where its list shows them, as a load (opening, a jump) left them:
 * [snapshot] is the repository's history right after it. The history reaches the view model on another path, a little
 * later; until it does ([ChatHistory.windowId] older than the snapshot's), the items come from [snapshot], so the new
 * messages and the [anchor] show in the same state.
 */
internal class ShownWindow(
    val anchor: ListAnchor,
    val snapshot: ChatHistory,
)

/** The last message read when the chat is first shown, if anything is unread; else [NO_UNREAD_DIVIDER]. */
private fun Chat.unreadAfterId(): Long = if (unreadCount > 0) lastReadInboxMessageId else NO_UNREAD_DIVIDER

/** The place is above the bottom of a chat whose newest message is [newestId]. */
private fun ListPlace.isAbove(newestId: Long): Boolean =
    !atEnd && (messageId < newestId || (messageId == newestId && scroll.below != 0))

/** The place as the target of an anchor. */
private val ListPlace.target: AnchorTarget
    get() = AnchorTarget.Message(messageId, highlight = false, atBottom = true, scroll = scroll)

/**
 * Where the conversation opens: around the newest message the list showed before process death ([restored]), the
 * message search found ([initialMessageId]), the unread divider, the newest message the list showed when the user left
 * the conversation ([left]), the start of a thread never read ([neverRead]), or the newest message.
 */
private fun openTarget(
    restored: ListPlace?,
    initialMessageId: Long?,
    unreadAfter: Long,
    left: ListPlace?,
    neverRead: Boolean,
): AnchorTarget =
    when {
        restored != null -> restored.target
        initialMessageId != null -> AnchorTarget.Message(initialMessageId)
        unreadAfter != NO_UNREAD_DIVIDER && unreadAfter > 0 -> AnchorTarget.Unread
        left != null -> left.target
        neverRead -> AnchorTarget.Start
        else -> AnchorTarget.Newest
    }

/**
 * Loads the messages [target] shows: around its message, around the last message read, around the message that starts
 * thread [threadId], or the newest page.
 */
private suspend fun MessageRepository.loadFor(
    chatId: Long,
    target: AnchorTarget,
    unreadAfter: Long,
    threadId: Long?,
): Outcome<Unit> =
    when (target) {
        is AnchorTarget.Message -> loadAround(chatId, target.messageId)
        AnchorTarget.Unread -> loadAround(chatId, unreadAfter)
        AnchorTarget.Start -> loadAround(chatId, checkNotNull(threadId) { "Only a thread opens at its start" })
        AnchorTarget.Newest -> loadNewest(chatId)
    }
