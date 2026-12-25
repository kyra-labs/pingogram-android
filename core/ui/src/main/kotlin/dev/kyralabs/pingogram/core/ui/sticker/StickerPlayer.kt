package dev.kyralabs.pingogram.core.ui.sticker

import android.animation.ValueAnimator
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.WindowInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds

/**
 * Renders the frames of [animation] in turn at [width] × [height] pixels, at most
 * [AnimatedStickers.MAX_FRAMES_PER_SECOND] per second, into one of two bitmaps while the other shows, and hands each to
 * [show]: what an animated sticker ([AnimatedSticker]), the custom emoji of a text (`customEmoji`) and an effect
 * ([StickerEffect]) play with. [owner] is what an effect over this sticker names it by ([AnimationPlaces.borrow]);
 * [turns] is how often it plays on screen, whatever [AnimatedStickers.loop] says.
 * [draws] counts the draws of what shows the frames: a frame that is not drawn within [OFF_SCREEN_TIMEOUT] means it
 * left the screen (a lazy list keeps items composed but not placed).
 *
 * The frames follow the clock ([AnimatedStickers.timeSource]): one that renders late is skipped rather than shown
 * late, so a sticker keeps its pace on a busy device. Stickers and custom emoji show theirs at the same moments
 * ([SharedPace]); video stickers and effects by their own time ([OwnPace]). Its renderer is built once it first plays,
 * not for a sticker that only ever shows its first frame (the frame cache's, [AnimatedStickers.firstFrame]), and frees
 * what it holds whenever the sticker stops ([StickerFrameRenderer.release]). A video sticker that keeps running late,
 * [LATE_LIMIT] of its last [LATE_WINDOW] frames, plays on at [SLOW_FRAMES_PER_SECOND] frames per second
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`).
 */
internal class StickerPlayer(
    private val stickers: AnimatedStickers,
    private val animation: StickerAnimation,
    width: Int,
    height: Int,
    private val draws: StateFlow<Long>,
    private val owner: Any? = null,
    private val turns: Int? = null,
    private val show: (ImageBitmap) -> Unit,
) {
    /** The bitmaps it draws into. */
    internal val frames = StickerFrames(animation, width, height, stickers.dispatcherFor(animation))
    private val slots = stickers.slotsFor(animation)
    private val still = stickers.stillFor(animation)
    private var step = animation.stepAt(AnimatedStickers.MAX_FRAMES_PER_SECOND)

    /** Which of the last [LATE_WINDOW] frames came late, a bit each, the newest lowest. */
    private var lateFrames = 0

    /** The frame showing, of the animation's [StickerAnimation.frameCount]. */
    internal var frame = 0
        private set

    /** How many times it went through its last frame since it started showing. */
    private var played = 0

    /** It played as often as it may: [turns] times, or once with looping off. */
    private val isOver: Boolean get() = played >= (turns ?: if (stickers.loop.value) Int.MAX_VALUE else 1)

    /** Its renderer could not draw a frame: it never plays again, nor holds a slot. */
    private var failed = false

    /**
     * Plays for as long as the caller runs: whenever the window has the focus and what shows the frames is on screen
     * (drawn after [requestDraw]), holding one of the [AnimatedStickers.slots] while it plays. An effect may borrow the
     * place: it then holds its frame, and plays on from it once the place is back.
     */
    suspend fun playOnScreen(
        windowInfo: WindowInfo,
        requestDraw: () -> Unit,
    ) {
        while (true) {
            awaitOnScreen(windowInfo, requestDraw)
            val place = acquirePlaceOnScreen(requestDraw) ?: continue
            try {
                do {
                    playWhile(shared = !animation.isVideo) { !place.isLent && mayPlay(windowInfo) && !isOver }
                    val lent = place.isLent
                    place.awaitReturn()
                } while (lent && isDrawn(requestDraw))
            } finally {
                try {
                    frames.releaseRenderer()
                } finally {
                    place.release()
                }
            }
            // Trying again would fail again, every frame.
            if (failed) awaitCancellation()
            if (still.value || isOver) rest()
        }
    }

    /**
     * Plays the animation once, from its first frame to its last, whatever [AnimatedStickers.loop] says, then frees its
     * bitmaps. [onStart] runs once its first frame is on screen. It ends early once it may not play any more
     * ([mayPlay]) or its frames are no longer drawn. Its place is the caller's.
     */
    suspend fun playOnce(
        windowInfo: WindowInfo,
        onStart: () -> Unit,
    ) {
        try {
            if (showFrame()) {
                onStart()
                playWhile(shared = false) { mayPlay(windowInfo) && played == 0 }
            }
        } finally {
            frames.freeBitmaps()
            frames.releaseRenderer()
        }
    }

    /** Whether the window has the focus and stickers need not hold still. */
    fun mayPlay(windowInfo: WindowInfo): Boolean = windowInfo.isWindowFocused && !still.value

    /**
     * Back to the first frame, which stays while power saving is on; or, having played as often as it may, until
     * looping is turned on again or it is to play once more, and with [turns] for as long as the caller runs.
     */
    private suspend fun rest() {
        frame = 0
        try {
            frames.draw(frame)?.let(show)
        } finally {
            // It rests on that frame: nothing more to decode for now.
            frames.releaseRenderer()
        }
        if (turns != null && isOver) awaitCancellation()
        if (turns == null && !still.value) {
            merge(stickers.loop.filter { it }, stickers.replays.filter { it == owner }).first()
        }
        played = 0
    }

    /** Draws frame [next] and shows it, at [pace]; whether it reached the screen. One not drawn leaves what shows. */
    private suspend fun showFrame(
        next: Int = frame,
        pace: StickerPace? = null,
    ): Boolean {
        val image = frames.draw(next) { pace?.awaitShow() }
        failed = image == null
        val drawn = draws.value
        if (image != null) {
            frame = next
            show(image)
        }
        return image != null && draws.passes(drawn)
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

    /** Whether what shows the frames is drawn in time once asked to: it is still on screen. */
    private suspend fun isDrawn(requestDraw: () -> Unit): Boolean {
        val drawn = draws.value
        requestDraw()
        return draws.passes(drawn)
    }

    /**
     * Takes one of the [AnimatedStickers.slots], waiting in line only while on screen: every [OFF_SCREEN_TIMEOUT] of
     * waiting it asks for a draw, and leaves the line, null, if none comes. A sticker that scrolled away no longer
     * holds a place, to take a slot only to find it is gone.
     *
     * A slot taken is noted as it is taken: the UI dispatcher has no timer of its own, so the timeout fires on another
     * thread, and can do so after the slot was taken but before [withTimeoutOrNull] returns, which then says none was.
     */
    private suspend fun acquirePlaceOnScreen(requestDraw: () -> Unit): AnimationPlaces.Place? {
        var place: AnimationPlaces.Place? = null
        do {
            try {
                withTimeoutOrNull(OFF_SCREEN_TIMEOUT) { place = slots.acquire(owner) }
            } catch (e: CancellationException) {
                // Stopped just after taking a slot: it goes back.
                place?.release()
                throw e
            }
        } while (place == null && isDrawn(requestDraw))
        return place
    }

    /**
     * Plays while [condition] holds and every frame is drawn in time, the frames following the clock: the one all
     * stickers share ([shared]) or its own.
     */
    private suspend fun playWhile(
        shared: Boolean,
        condition: () -> Boolean,
    ) {
        // From the frame showing; frames counted on, past the last one into the next turns.
        var position = frame.toLong()
        val pace =
            if (shared) {
                SharedPace(stickers.clock, animation.frameRate, position)
            } else {
                OwnPace(stickers.timeSource, animation, position)
            }
        // Asked before a turn's end counts: one it stops short of counts once it goes on.
        while (condition()) {
            val upcoming = pace.next(position, step)
            played += (upcoming / animation.frameCount - position / animation.frameCount).toInt()
            // Its last turn is over; that turn's last frame shows as long as the others.
            if (!condition()) return pace.awaitShow()
            if (animation.isVideo) noteLateness(late = upcoming > position + step)
            position = upcoming
            if (!showFrame((position % animation.frameCount).toInt(), pace)) return
            pace.awaitDraw(position, step)
        }
    }

    /** Records whether a frame came [late]; once too many did, it plays on at [SLOW_FRAMES_PER_SECOND]. */
    private fun noteLateness(late: Boolean) {
        lateFrames = ((lateFrames shl 1) or (if (late) 1 else 0)) and LATE_WINDOW_MASK
        if (Integer.bitCount(lateFrames) >= LATE_LIMIT) step = maxOf(step, animation.stepAt(SLOW_FRAMES_PER_SECOND))
    }
}

/** Frames it moves on by at a time to play at most [framesPerSecond]. */
private fun StickerAnimation.stepAt(framesPerSecond: Int) = ceil(frameRate / framesPerSecond).toInt().coerceAtLeast(1)

/** Whether these draws go past [count] in time: what shows the frames is on screen. */
private suspend fun StateFlow<Long>.passes(count: Long): Boolean =
    withTimeoutOrNull(OFF_SCREEN_TIMEOUT) { first { it > count } } != null

/** Whether [animation] plays at all: more than one frame, animations on, and not in previews or screenshots. */
internal fun AnimatedStickers.plays(animation: StickerAnimation): Boolean =
    animate && animation.frameCount >= 2 && ValueAnimator.areAnimatorsEnabled()

/** Long enough for a frame to be drawn on a busy device; any longer and an off-screen sticker keeps its slot. */
private val OFF_SCREEN_TIMEOUT = 250.milliseconds

/** The frames over which a video sticker's lateness counts: a second at 30 frames per second. */
private const val LATE_WINDOW = 30
private const val LATE_WINDOW_MASK = (1 shl LATE_WINDOW) - 1

/** Late frames, of the last [LATE_WINDOW], after which a video sticker slows down. */
private const val LATE_LIMIT = 6

/** What a video sticker that keeps running late slows down to. */
private const val SLOW_FRAMES_PER_SECOND = 15
