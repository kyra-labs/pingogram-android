package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import dev.kyralabs.pingogram.core.ui.transition.maxThrow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pulls a profile down at its top: the header's picture grows to the page's width and takes everything under it along
 * (`docs/DESIGN_SYSTEM.md` §5.1), and scrolling up gives the way back before the bar collapses. Only a finger or a
 * stylus that came down with the page [atTop] pulls. Let go, it goes to either end on [spring], at once without one,
 * and where it was thrown if that was faster than [flingSpeed].
 */
@Stable
internal class HeaderPicturePull(
    private val scope: CoroutineScope,
    private val flingSpeed: Float,
    private val atTop: () -> Boolean,
) : NestedScrollConnection {
    /**
     * How many pixels lower the page is than at rest: as far as the finger went up to [way], and [RESISTED] of what it
     * goes from there on.
     */
    var distance by mutableFloatStateOf(0f)
        private set

    /** Whether the picture is anywhere but at rest, or on its way there: what the layer behind the bar draws. */
    var isLifted by mutableStateOf(false)
        private set

    var spring: FiniteAnimationSpec<Float>? = null

    /** Says, as a finger comes down, how far the picture can be pulled; null where the page has no room for it. */
    var measureRoom: () -> HeaderPictureRoom? = { null }

    /** Whether there is a picture to pull: not until it is loaded, and never one of initials. */
    var hasPicture: () -> Boolean = { false }

    /** What the picture has on its way: the last [measureRoom]. */
    var room = HeaderPictureRoom()
        private set

    /** How far the picture can be pulled until it is as wide as the page, in pixels. */
    val way: Int get() = room.way

    /** [distance] in whole pixels, as the header is laid out. */
    val shift: Int get() = distance.roundToInt()

    /** How far open the picture is: 0 at rest, 1 as wide as the page; a little past both as it springs. */
    val progress: Float get() = if (way > 0) shift.toFloat() / way else 0f

    private var isTouched = false
    private var isHeld = false
    private var settling: Job? = null

    /** A finger or stylus came down on the page. */
    fun touch() {
        val isAtTop = atTop()
        if (isAtTop && !isLifted) room = measureRoom().takeIf { hasPicture() } ?: HeaderPictureRoom()
        isTouched = isAtTop && way > 0
    }

    /** The last finger left the page. */
    fun leave() {
        isTouched = false
    }

    /** Puts the picture to rest at once. */
    fun drop() {
        settling?.cancel()
        isHeld = false
        distance = 0f
        isLifted = false
    }

    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset =
        when {
            !isLifted || available.y >= 0f -> {
                Offset.Zero
            }

            isTouched -> {
                Offset(0f, drag(available.y))
            }

            else -> {
                if (settling?.isActive != true) settle(open = false, velocity = 0f)
                Offset(0f, available.y)
            }
        }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        val pulls = isTouched && source == NestedScrollSource.UserInput && available.y > 0f
        return if (pulls) Offset(0f, drag(available.y)) else Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!isHeld) return Velocity.Zero
        val open = if (abs(available.y) > flingSpeed) available.y > 0f else distance >= way * OPENS_FROM
        settle(open, available.y)
        return Velocity(0f, available.y)
    }

    /** Moves the picture with a finger that moved by [delta]; returns what of it that took. */
    private fun drag(delta: Float): Float {
        settling?.cancel()
        val from = if (distance > way) way + (distance - way) / RESISTED else distance
        val to = if (delta < 0f) (from + delta).coerceAtLeast(0f) else from + delta
        distance = if (to > way) way + (to - way) * RESISTED else to
        isLifted = to != 0f
        isHeld = isLifted
        return to - from
    }

    private fun settle(
        open: Boolean,
        velocity: Float,
    ) {
        isHeld = false
        settling?.cancel()
        val end = if (open) way.toFloat() else 0f
        settling =
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                spring?.let { spec ->
                    // No faster than what keeps the picture near its end, however hard it is thrown.
                    val fastest = maxThrow(spec) * abs(end - distance)
                    animate(distance, end, velocity.coerceIn(-fastest, fastest), spec) { value, _ -> distance = value }
                }
                distance = end
                isLifted = open
            }
    }
}

/** How much of the finger's way the picture takes once it is as wide as the page. */
private const val RESISTED = 0.3f

/** From how much of the way on the picture opens when it is let go at rest. */
private const val OPENS_FROM = 0.4f
