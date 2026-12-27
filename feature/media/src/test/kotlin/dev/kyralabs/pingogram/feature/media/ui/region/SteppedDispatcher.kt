package dev.kyralabs.pingogram.feature.media.ui.region

import kotlinx.coroutines.CoroutineDispatcher
import kotlin.coroutines.CoroutineContext

/** Runs what is queued one task at a time, so that a test can act between two decodes. */
internal class SteppedDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) {
        queue.addLast(block)
    }

    fun step(): Boolean = queue.removeFirstOrNull()?.also { it.run() } != null

    fun runAll() {
        var steps = 0
        while (step()) check(++steps < MAX_STEPS) { "never idle" }
    }

    private companion object {
        const val MAX_STEPS = 10_000
    }
}
