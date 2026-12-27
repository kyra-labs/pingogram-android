package dev.kyralabs.pingogram.feature.chat.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * What a finger held beside a message selects in [ChatSelection] while it slides on ([over]), until it is up ([end]):
 * the messages between the one it was held beside and the one it is at, on top of what was [selected] before. Held
 * beside a selected message, it deselects them instead. Runs in [scope], on the main thread, as the selection does.
 */
internal class SelectionSlide(
    private val scope: CoroutineScope,
    private val current: suspend () -> ActionContext?,
    private val selected: () -> Set<Long>,
    private val write: (Set<Long>) -> Unit,
) {
    private var start: Start? = null
    private var writing: Job? = null

    /**
     * The finger has slid over [messageIds], the first the one it was held beside: selects them all, an album as a
     * whole. Those it slid back from are no longer among them, and so are as they were before.
     */
    fun over(messageIds: List<Long>) {
        val first = messageIds.firstOrNull() ?: return
        val start = start ?: selected().let { Start(it, selects = first !in it) }.also { start = it }
        // Each call has them all, so only the last one counts.
        writing?.cancel()
        writing =
            scope.launch {
                val history = current()?.history ?: return@launch
                val albums = itemUnits(history.messages).filter { unit -> messageIds.any(unit::contains) }
                val passed = messageIds + albums.flatMap { unit -> unit.messages.map { it.id } }
                write(if (start.selects) start.before + passed else start.before - passed.toSet())
            }
    }

    /** The finger is up. */
    fun end() {
        start = null
    }

    /** What was selected as the finger was held, and whether it selects the messages it passes or deselects them. */
    private class Start(
        val before: Set<Long>,
        val selects: Boolean,
    )
}
