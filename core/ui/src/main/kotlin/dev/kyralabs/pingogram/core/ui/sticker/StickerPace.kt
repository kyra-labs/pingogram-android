package dev.kyralabs.pingogram.core.ui.sticker

import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.TimeSource

/**
 * When the frames of one sticker show, from where it starts to play until it stops, by their position: counted on past
 * its last frame into the next turns. A late frame is skipped: the next one is the one due by the clock.
 */
internal interface StickerPace {
    /** The position to show after [position], [step] frames on, or more where it is late. */
    fun next(
        position: Long,
        step: Int,
    ): Long

    /** Waits until the frame of [next], drawn into its bitmap, is to show. */
    suspend fun awaitShow()

    /** Waits, the frame at [position] on screen, until the next one is to be drawn. */
    suspend fun awaitDraw(
        position: Long,
        step: Int,
    )
}

/** By [animation]'s own time from [start], each frame drawn as it is due: effects and video stickers. */
internal class OwnPace(
    timeSource: TimeSource.WithComparableMarks,
    private val animation: StickerAnimation,
    start: Long,
) : StickerPace {
    private val origin = timeSource.markNow() - timeOf(start)

    override fun next(
        position: Long,
        step: Int,
    ): Long {
        val due = origin.elapsedNow().inWholeMicroseconds * animation.frameRate / MICROS_PER_SECOND
        return maxOf(position + step, due.toLong() / step * step)
    }

    override suspend fun awaitShow() = Unit

    override suspend fun awaitDraw(
        position: Long,
        step: Int,
    ) = delay(timeOf(position + step) - origin.elapsedNow())

    /** When the frame at [position] is due, from the start of the animation. */
    private fun timeOf(position: Long) = (position * MICROS_PER_SECOND / animation.frameRate).toDouble().microseconds
}

/**
 * On the ticks of [clock], which all stickers share, at [frameRate] frames per second from [start]: each frame is drawn
 * ahead of its tick, the first one at or after its own time, and shows on it. A window that takes longer than a tick to
 * draw draws all stickers together as it is: the frame due by then shows at once.
 */
internal class SharedPace(
    private val clock: StickerClock,
    private val frameRate: Float,
    private val start: Long,
) : StickerPace {
    /** When [start] was due, in ticks, and the tick the next frame shows on. */
    private val startedAt = clock.now
    private var tick = clock.nextTick

    /** When the last frame was shown, in ticks; it is drawn by the time of [next]. */
    private var shownAt = startedAt

    override fun next(
        position: Long,
        step: Int,
    ): Long {
        val stepsPerTick = frameRate.toDouble() / (step * AnimatedStickers.MAX_FRAMES_PER_SECOND)
        val upcoming = (position - start) / step + 1
        val first = if (clock.now - shownAt < 1) clock.nextTick else clock.nextTick - 1
        tick = maxOf(first, ceil(startedAt + upcoming / stepsPerTick - ROUNDING).toLong())
        return start + floor((tick - startedAt) * stepsPerTick + ROUNDING).toLong() * step
    }

    override suspend fun awaitShow() {
        clock.awaitTick(tick)
        shownAt = clock.now
    }

    override suspend fun awaitDraw(
        position: Long,
        step: Int,
    ) = Unit
}

private const val MICROS_PER_SECOND = 1_000_000f

/** Keeps a frame due exactly on a tick on it. */
private const val ROUNDING = 1e-6
