package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What a finger held beside a message selects in [ChatSelection] while it slides on ([over]), until it is up ([end]):
 * the messages between the one it was held beside and the one it is at, on top of what was [selected] before. Held
 * beside a selected message, it deselects them instead. Past [MAX_SELECTED] it takes no more, and calls [onLimit] once.
 * Runs in [scope], on the main thread, as the selection does.
 */
internal class SelectionSlide(
    private val scope: CoroutineScope,
    private val current: suspend () -> ActionContext?,
    private val selected: () -> Set<Long>,
    private val write: (Set<Long>) -> Unit,
    private val onLimit: () -> Unit,
) {
    private var start: Start? = null
    private var writing: Job? = null
    private val _state = MutableStateFlow(State())

    /** How the slide goes; at rest between two. */
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * The finger has slid over [messageIds], the first the one it was held beside: selects them all, an album as a
     * whole. Those it slid back from are no longer among them, and so are as they were before.
     */
    fun over(messageIds: List<Long>) {
        val first = messageIds.firstOrNull() ?: return
        val start = start ?: selected().let { Start(it, selects = first !in it) }.also { start = it }
        _state.update { it.copy(isActive = true) }
        // Each call has them all, so only the last one counts.
        writing?.cancel()
        writing =
            scope.launch {
                val history = current()?.history ?: return@launch
                val units = itemUnits(history.messages).map { unit -> unit.messages.map { it.id } }
                val passed = messageIds.map { id -> units.firstOrNull { id in it } ?: listOf(id) }
                if (start.selects) select(passed, start) else write(start.before - passed.flatten().toSet())
            }
    }

    private fun select(
        passed: List<List<Long>>,
        start: Start,
    ) {
        val ids = start.before.plusWithinLimit(passed)
        val isFull = !ids.containsAll(passed.flatten())
        _state.update { it.copy(isFull = it.isActive && isFull) }
        write(ids)
        if (isFull && !start.saidLimit) {
            start.saidLimit = true
            onLimit()
        }
    }

    /** The finger is up. */
    fun end() {
        start = null
        _state.value = State()
    }

    /** Whether a finger slides ([isActive]), and has passed more messages than can be selected ([isFull]). */
    data class State(
        val isActive: Boolean = false,
        val isFull: Boolean = false,
    )

    /** What was selected as the finger was held, and whether it selects the messages it passes or deselects them. */
    private class Start(
        val before: Set<Long>,
        val selects: Boolean,
    ) {
        var saidLimit = false
    }
}

/** How many messages can be selected: as many as can be forwarded at once. */
internal const val MAX_SELECTED = MessageActionRepository.MAX_FORWARDED

/**
 * These selected messages and those of [units] in their order, each unit a message or an album's every item, up to the
 * first that would pass [MAX_SELECTED].
 */
internal fun Set<Long>.plusWithinLimit(units: List<List<Long>>): Set<Long> {
    val ids = LinkedHashSet(this)
    for (unit in units) {
        if (ids.size + unit.count { it !in ids } > MAX_SELECTED) break
        ids += unit
    }
    return ids
}
