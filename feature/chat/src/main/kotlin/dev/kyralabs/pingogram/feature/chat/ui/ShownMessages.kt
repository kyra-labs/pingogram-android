package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The messages the list of chat [chatId]'s conversation shows, and what keeps them there, for [ChatWindow], whose
 * [state] it shares. A conversation outlives its messages: TDLib unloads them a minute after the chat was closed, all
 * of them or all but the newest. An opening can also end without any. Back on screen, what the list showed stays there
 * while the messages it was at load again, and the list does not move.
 *
 * [loadAnchor] loads what the conversation's anchor needs, for a list that has shown nothing yet; [showAt] anchors the
 * list anew, where the message it was at was deleted meanwhile. Loads run in [scope], on the main thread.
 */
internal class ShownMessages(
    private val chatId: Long,
    private val repository: MessageRepository,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<WindowState>,
    private val loadAnchor: suspend () -> Outcome<Unit>,
    private val showAt: suspend (AnchorTarget) -> Unit,
) {
    /**
     * The messages on screen, from the oldest to the newest, as the list last reported them; null from a new anchor on
     * ([onAnchored]) until the list reports what it shows there.
     */
    @Volatile
    private var visible: LongRange? = null

    /** The newest message of what the conversation shows ([following]). */
    @Volatile
    private var newestId: Long? = null

    /** The window ([ChatHistory.windowId]) those are from; null before there are any. */
    @Volatile
    private var windowId: Long? = null

    /** Loading the messages on screen again. */
    @Volatile
    private var reloading: Job? = null

    /** The list shows messages [ids]. */
    fun onVisible(ids: Set<Long>) {
        if (ids.isEmpty()) return
        visible = ids.min()..ids.max()
    }

    /** The list goes to a new anchor. */
    fun onAnchored() {
        visible = null
    }

    /**
     * What the conversation shows of [histories], the repository's history: everything, but once the messages the list
     * shows are gone from it, nothing until they are loaded again ([reload]), so they stay there. They load once the
     * screen is in sight ([onScreen]): before, TDLib would only unload them again. If that fails, "Try again", an end
     * coming near or the screen coming back tries again.
     *
     * The messages an opening or a jump loads reach the repository's history before the load returns, which is when
     * their anchor is known: until both show in one state, the conversation keeps what it shows ([isAheadOfAnchor]).
     */
    fun following(
        histories: Flow<ChatHistory>,
        onScreen: Flow<Boolean>,
    ): Flow<ChatHistory> =
        flow {
            // In sight, once it holds what the list shows, only losing every message matters: pages and jumps change
            // the rest.
            var follows = false
            combine(histories, state, onScreen) { live, _, isOnScreen -> live to isOnScreen }
                .collect { (live, isOnScreen) ->
                    if (!isOnScreen || !live.isLoaded) follows = false
                    if (isAheadOfAnchor(live)) return@collect
                    follows = follows || state.value.shown == null || live.holds(visible)
                    when {
                        follows -> {
                            newestId = live.messages.firstOrNull()?.id
                            windowId = live.windowId
                            emit(live)
                        }

                        !isOnScreen -> {
                            state.update { it.copy(reloadError = null) }
                        }

                        state.value.reloadError == null -> {
                            reload()
                        }
                    }
                }
        }.distinctUntilChanged { old, new -> old === new }

    /**
     * Whether [live] has other messages than the conversation shows while an opening or a jump loads some: likely
     * those, without their anchor. From the state as it is now, which a combined one can be behind. Without such a load
     * the conversation follows: the messages on screen loaded again, or another part of the app loaded the newest.
     */
    private fun isAheadOfAnchor(live: ChatHistory): Boolean {
        val now = state.value
        val followed = windowId ?: return false
        return now.replacing.isNotEmpty() && live.windowId > maxOf(followed, now.shown?.snapshot?.windowId ?: 0)
    }

    /** Loads the messages on screen again, unless they load already. */
    fun reload() {
        val before = state.getAndUpdate { it.copy(isReloading = true, reloadError = null) }
        if (!before.isReloading) startReload()
    }

    /** Loads the messages on screen again, in place of a load of them that still waits. */
    fun retry() {
        state.update { it.copy(isReloading = true, reloadError = null) }
        startReload()
    }

    private fun startReload() {
        reloading?.cancel()
        reloading =
            scope.launch {
                val result = loadVisible()
                val at = visible?.last
                // At the newest message the list stays at the end, whatever is there now.
                if (result is Outcome.Success && at != null && at != newestId) {
                    val loaded = repository.history(chatId).first().messages
                    // One still there keeps the list's place by itself: its entries have the same keys.
                    val isDeleted = loaded.isNotEmpty() && loaded.findById(at) == null
                    if (isDeleted) showAt(AnchorTarget.Message(at, highlight = false, atBottom = true))
                }
                state.update { it.copy(isReloading = false, reloadError = (result as? Outcome.Failure)?.error) }
            }
    }

    /**
     * Loads a page around the newest message on screen, then more until the history holds everything there: TDLib's
     * first local answers often hold a single message.
     */
    private suspend fun loadVisible(): Outcome<Unit> {
        var loaded = repository.history(chatId).first()
        var result: Outcome<Unit> = Outcome.Success(Unit)
        var pages = 0
        while (result is Outcome.Success && !loaded.holds(visible) && pages < MAX_PAGES) {
            result = loadMissing(loaded, isFirst = pages == 0)
            loaded = repository.history(chatId).first()
            pages++
        }
        if (result is Outcome.Success && !loaded.holds(visible)) {
            // As much of them as there is.
            visible = null
            if (!loaded.isLoaded) result = Outcome.Failure(DomainError.Unknown(0, "No messages came"))
        }
        return result
    }

    /** The next page of the messages on screen that [loaded] lacks; the first one is around the newest of them. */
    private suspend fun loadMissing(
        loaded: ChatHistory,
        isFirst: Boolean,
    ): Outcome<Unit> {
        val visible = visible
        val oldestId = loaded.messages.lastOrNull()?.id
        val newestId = loaded.messages.firstOrNull()?.id
        return when {
            visible == null -> {
                loadAnchor()
            }

            oldestId == null || newestId == null || (isFirst && visible.last !in oldestId..newestId) -> {
                repository.loadAround(chatId, visible.last)
            }

            visible.first < oldestId && !loaded.reachedStart -> {
                repository.loadOlder(chatId)
            }

            else -> {
                repository.loadNewer(chatId)
            }
        }
    }

    private companion object {
        /** The most pages that bring the messages on screen back, however few each has. */
        const val MAX_PAGES = 8
    }
}

/** Whether there is something to show, or nothing at all in the chat: not messages dropped and not loaded again. */
private val ChatHistory.isLoaded: Boolean get() = messages.isNotEmpty() || reachedStart

/** Whether the history has what there is in [visible], the messages on screen from the oldest to the newest. */
private fun ChatHistory.holds(visible: LongRange?): Boolean =
    if (messages.isEmpty() || visible == null) {
        isLoaded
    } else {
        (reachedStart || messages.last().id <= visible.first) && (reachedEnd || messages.first().id >= visible.last)
    }
