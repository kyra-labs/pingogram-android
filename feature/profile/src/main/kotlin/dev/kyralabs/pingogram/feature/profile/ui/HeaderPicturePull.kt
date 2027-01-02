package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import dev.kyralabs.pingogram.core.ui.haptics.PullHaptics
import dev.kyralabs.pingogram.core.ui.haptics.rememberPullHaptics
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.core.ui.transition.maxThrow
import dev.kyralabs.pingogram.core.ui.transition.profilePictureSpec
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
 * and where it was thrown if that was faster than [flingSpeed]. The finger feels the pull and the line from which
 * letting go opens the picture ([haptics]).
 */
@Stable
internal class HeaderPicturePull(
    private val scope: CoroutineScope,
    private val flingSpeed: Float,
    private val haptics: PullHaptics? = null,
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

    /** The [distance] from which letting go opens the picture. */
    private val openingLine: Float get() = way * OPENS_FROM

    private var isTouched = false
    private var isHeld = false
    private var settling: Job? = null

    /** A finger or stylus came down on the page. */
    fun touch() {
        val isAtTop = atTop()
        if (isAtTop && !isLifted) room = measureRoom().takeIf { hasPicture() } ?: HeaderPictureRoom()
        isTouched = isAtTop && way > 0
        haptics?.start(distance, openingLine)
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
        val open = if (abs(available.y) > flingSpeed) available.y > 0f else distance >= openingLine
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
        haptics?.pulledTo(distance, openingLine)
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

/** The pull of a page that scrolls with [gridState] under a bar that collapses with [scrollBehavior]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberHeaderPicturePull(
    gridState: LazyGridState,
    scrollBehavior: TopAppBarScrollBehavior,
): HeaderPicturePull {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val flingSpeed = with(density) { MaterialTheme.sizes.profilePictureFling.toPx() }
    val spring = if (isReducedMotion()) null else MaterialTheme.motionScheme.profilePictureSpec<Float>()
    val haptics = rememberPullHaptics()
    // Another density is another layout: the picture starts at rest in it.
    val pull =
        remember(gridState, scrollBehavior, scope, density, flingSpeed, haptics) {
            HeaderPicturePull(scope, flingSpeed, haptics) {
                !gridState.canScrollBackward && scrollBehavior.state.collapsedFraction < NEARLY_EXPANDED
            }
        }
    SideEffect { pull.spring = spring }
    return pull
}

/**
 * Lets [pull] take the scrolls of a page whose bar collapses with [scrollBehavior], after the page and the bar on the
 * way down and before them on the way up, and tells it when a finger is on the page.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun Modifier.pullsHeaderPicture(
    pull: HeaderPicturePull,
    scrollBehavior: TopAppBarScrollBehavior,
): Modifier =
    this
        .pointerInput(pull) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.type == PointerType.Touch || down.type == PointerType.Stylus) pull.touch()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
                pull.leave()
            }
        }.nestedScroll(pull)
        .nestedScroll(scrollBehavior.nestedScrollConnection)

/**
 * Makes a drag on the header itself do what one on the page does ([pullsHeaderPicture]). Material's bar would take it
 * for itself, so the bar gets [withoutDrag].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Modifier.dragsHeaderPicture(
    pull: HeaderPicturePull,
    scrollBehavior: TopAppBarScrollBehavior,
): Modifier {
    val bar = scrollBehavior.nestedScrollConnection
    val source = NestedScrollSource.UserInput
    return draggable(
        orientation = Orientation.Vertical,
        state =
            rememberDraggableState { delta ->
                var left = Offset(0f, delta)
                left -= pull.onPreScroll(left, source)
                left -= bar.onPreScroll(left, source)
                val used = bar.onPostScroll(Offset.Zero, left, source)
                pull.onPostScroll(used, left - used, source)
            },
        onDragStopped = { speed ->
            val velocity = Velocity(0f, speed)
            bar.onPostFling(Velocity.Zero, velocity - pull.onPreFling(velocity))
        },
    )
}

/** This behavior for a bar that isn't dragged by itself: all Material reads from `isPinned`. */
@OptIn(ExperimentalMaterial3Api::class)
internal fun TopAppBarScrollBehavior.withoutDrag(): TopAppBarScrollBehavior =
    object : TopAppBarScrollBehavior by this {
        override val isPinned = true
    }

/** How much of the finger's way the picture takes once it is as wide as the page. */
private const val RESISTED = 0.3f

/** From how much of the way on the picture opens when it is let go at rest. */
private const val OPENS_FROM = 0.4f

/** Material leaves a bar that is less collapsed than this as it is, rather than expand it. */
private const val NEARLY_EXPANDED = 0.01f
