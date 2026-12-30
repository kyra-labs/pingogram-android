package dev.kyralabs.pingogram.core.ui.sticker

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeSource

/**
 * The moments, [AnimatedStickers.MAX_FRAMES_PER_SECOND] ticks a second, at which all playing stickers show their next
 * frame, so the window draws once for all of them. No timer runs while none waits. Main thread only, as the players.
 */
internal class StickerClock(
    timeSource: TimeSource.WithComparableMarks,
) {
    private val start = timeSource.markNow()
    private val waiting = HashMap<Long, CompletableDeferred<Unit>>()

    /** How many ticks have passed, and what share of the next one. */
    val now: Double get() = start.elapsedNow().inWholeNanoseconds.toDouble() / TICK_NANOS

    /** The first tick still to come. */
    val nextTick: Long get() = now.toLong() + 1

    /**
     * Returns at [tick], at once if it has passed. Each caller waits by a timer of its own, so any of them may leave;
     * the first that is up lets all the others go too, and their frames reach the same draw of the window.
     */
    suspend fun awaitTick(tick: Long) {
        val left = (tick * TICK_NANOS).nanoseconds - start.elapsedNow()
        if (!left.isPositive()) return
        val passed = waiting.getOrPut(tick) { CompletableDeferred() }
        try {
            withTimeoutOrNull(left) { passed.await() }
        } finally {
            waiting.remove(tick, passed)
        }
        passed.complete(Unit)
    }

    private companion object {
        const val TICK_NANOS = 1_000_000_000L / AnimatedStickers.MAX_FRAMES_PER_SECOND
    }
}
