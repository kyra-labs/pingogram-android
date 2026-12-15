package dev.kyralabs.pingogram.core.ui.sticker

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.WindowInfo
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds

/**
 * Renders the frames of [animation] in turn at [width] × [height] pixels, at most
 * [AnimatedStickers.MAX_FRAMES_PER_SECOND] per second, into one of two bitmaps while the other shows, and hands each to
 * [show]: what an animated sticker ([AnimatedSticker]) and the custom emoji of a text (`customEmoji`) play with.
 * [draws] counts the draws of what shows the frames: a frame that is not drawn within [OFF_SCREEN_TIMEOUT] means it
 * left the screen (a lazy list keeps items composed but not placed).
 *
 * The frames follow the clock ([AnimatedStickers.timeSource]): one that renders late is skipped rather than shown
 * late, so a sticker keeps its pace on a busy device. Its renderer is built once it first plays, not for a sticker
 * that only ever shows its first frame (the frame cache's, [AnimatedStickers.firstFrame]), and frees what it holds
 * whenever the sticker stops ([StickerFrameRenderer.release]). A video sticker that keeps running late, [LATE_LIMIT] of
 * its last [LATE_WINDOW] frames, plays on at [SLOW_FRAMES_PER_SECOND] frames per second
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`).
 */
internal class StickerPlayer(
    private val stickers: AnimatedStickers,
    private val animation: StickerAnimation,
    private val width: Int,
    private val height: Int,
    private val draws: StateFlow<Long>,
    private val show: (ImageBitmap) -> Unit,
) {
    private val rendererBuilt = lazy { animation.newRenderer() }
    private val renderer by rendererBuilt
    private val dispatcher = stickers.dispatcherFor(animation)
    private val slots = stickers.slotsFor(animation)
    private val still = stickers.stillFor(animation)
    private var step = stepAt(AnimatedStickers.MAX_FRAMES_PER_SECOND)

    /** Which of the last [LATE_WINDOW] frames came late, a bit each, the newest lowest. */
    private var lateFrames = 0
    private val buffers = arrayOfNulls<Bitmap>(2)
    private val images = arrayOfNulls<ImageBitmap>(2)
    private var next = 0

    /** The frame showing, of the animation's [StickerAnimation.frameCount]. */
    internal var frame = 0
        private set

    /** It went through its last frame since it started showing: with looping off, it stops there. */
    private var played = false

    /** Its renderer could not draw a frame: it never plays again, nor holds a slot. */
    private var failed = false

    /**
     * Plays for as long as the caller runs: whenever the window has the focus and what shows the frames is on screen
     * (drawn after [requestDraw]), holding one of the [AnimatedStickers.slots] while it plays.
     */
    suspend fun playOnScreen(
        windowInfo: WindowInfo,
        requestDraw: () -> Unit,
    ) {
        while (true) {
            awaitOnScreen(windowInfo, requestDraw)
            if (!acquireSlotOnScreen(requestDraw)) continue
            try {
                playWhile { windowInfo.isWindowFocused && !still.value && (stickers.loop.value || !played) }
            } finally {
                try {
                    releaseRenderer()
                } finally {
                    slots.release()
                }
            }
            // Trying again would fail again, every frame.
            if (failed) awaitCancellation()
            if (still.value || (played && !stickers.loop.value)) {
                showFirstFrame()
                // Played once with looping off: it rests until looping is turned on again.
                if (!still.value) stickers.loop.first { it }
                played = false
            }
        }
    }

    /** Power saving turned on: back to the first frame, which stays until it is off again. */
    private suspend fun showFirstFrame() {
        frame = 0
        val index = next
        val drawn =
            withContext(dispatcher) {
                val bitmap = buffers[index] ?: createBitmap(width, height).also { buffers[index] = it }
                renderer.render(frame, bitmap).also {
                    // It rests on that frame: nothing more to decode for now.
                    renderer.release()
                }
            }
        // Not drawn: what shows stays.
        if (!drawn) return
        show(images[index] ?: checkNotNull(buffers[index]).asImageBitmap().also { images[index] = it })
        next = 1 - index
    }

    /** Returns once power saving lets it play, the window has the focus and the frames were drawn after asking. */
    private suspend fun awaitOnScreen(
        windowInfo: WindowInfo,
        requestDraw: () -> Unit,
    ) {
        still.first { !it }
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        val drawn = draws.value
        requestDraw()
        draws.first { it > drawn }
    }

    /**
     * Takes one of the [AnimatedStickers.slots], waiting in line only while on screen: every [OFF_SCREEN_TIMEOUT] of
     * waiting it asks for a draw, and leaves the line, false, if none comes. A sticker that scrolled away no longer
     * holds a place, to take a slot only to find it is gone.
     *
     * A slot taken is noted as it is taken: the UI dispatcher has no timer of its own, so the timeout fires on another
     * thread, and can do so after the slot was taken but before [withTimeoutOrNull] returns, which then says none was.
     */
    private suspend fun acquireSlotOnScreen(requestDraw: () -> Unit): Boolean {
        while (true) {
            var acquired = false
            try {
                withTimeoutOrNull(OFF_SCREEN_TIMEOUT) {
                    slots.acquire()
                    acquired = true
                }
            } catch (e: CancellationException) {
                // Stopped just after taking a slot: it goes back.
                if (acquired) slots.release()
                throw e
            }
            if (acquired) return true
            val drawn = draws.value
            requestDraw()
            if (withTimeoutOrNull(OFF_SCREEN_TIMEOUT) { draws.first { it > drawn } } == null) return false
        }
    }

    /** Plays while [condition] holds and every frame is drawn in time, the frames following the clock. */
    private suspend fun playWhile(condition: () -> Boolean) {
        // From the frame showing; frames counted on, past the last one into the next turns.
        val origin = stickers.timeSource.markNow() - timeOf(frame.toLong())
        var position = frame.toLong()
        while (condition()) {
            val due = origin.elapsedNow().inWholeMicroseconds * animation.frameRate / MICROS_PER_SECOND
            val upcoming = maxOf(position + step, due.toLong() / step * step)
            if (upcoming / animation.frameCount > position / animation.frameCount) played = true
            if (animation.isVideo) noteLateness(late = upcoming > position + step)
            position = upcoming
            frame = (position % animation.frameCount).toInt()
            val index = next
            val rendered =
                withContext(dispatcher) {
                    val bitmap = buffers[index] ?: createBitmap(width, height).also { buffers[index] = it }
                    renderer.render(frame, bitmap)
                }
            if (!rendered) {
                failed = true
                return
            }
            val image = images[index] ?: checkNotNull(buffers[index]).asImageBitmap().also { images[index] = it }
            val drawn = draws.value
            show(image)
            next = 1 - index
            withTimeoutOrNull(OFF_SCREEN_TIMEOUT) { draws.first { it > drawn } } ?: return
            delay(timeOf(position + step) - origin.elapsedNow())
        }
    }

    /** Records whether a frame came [late]; once too many did, it plays on at [SLOW_FRAMES_PER_SECOND]. */
    private fun noteLateness(late: Boolean) {
        lateFrames = ((lateFrames shl 1) or (if (late) 1 else 0)) and LATE_WINDOW_MASK
        if (Integer.bitCount(lateFrames) >= LATE_LIMIT) step = maxOf(step, stepAt(SLOW_FRAMES_PER_SECOND))
    }

    /** Frames it moves on by at a time to play at most [framesPerSecond]. */
    private fun stepAt(framesPerSecond: Int) = ceil(animation.frameRate / framesPerSecond).toInt().coerceAtLeast(1)

    /** Frees what its renderer holds, if it has one, off the main thread even while cancelled. */
    private suspend fun releaseRenderer() {
        if (rendererBuilt.isInitialized()) withContext(NonCancellable + dispatcher) { renderer.release() }
    }

    /** When frame [position] (counted on past the last frame) is due, from the start of the animation. */
    private fun timeOf(position: Long) = (position * MICROS_PER_SECOND / animation.frameRate).toDouble().microseconds
}

/** Whether [animation] plays at all: more than one frame, animations on, and not in previews or screenshots. */
internal fun AnimatedStickers.plays(animation: StickerAnimation): Boolean =
    animate && animation.frameCount >= 2 && ValueAnimator.areAnimatorsEnabled()

/** Long enough for a frame to be drawn on a busy device; any longer and an off-screen sticker keeps its slot. */
private val OFF_SCREEN_TIMEOUT = 250.milliseconds

private const val MICROS_PER_SECOND = 1_000_000f

/** The frames over which a video sticker's lateness counts: a second at 30 frames per second. */
private const val LATE_WINDOW = 30
private const val LATE_WINDOW_MASK = (1 shl LATE_WINDOW) - 1

/** Late frames, of the last [LATE_WINDOW], after which a video sticker slows down. */
private const val LATE_LIMIT = 6

/** What a video sticker that keeps running late slows down to. */
private const val SLOW_FRAMES_PER_SECOND = 15
