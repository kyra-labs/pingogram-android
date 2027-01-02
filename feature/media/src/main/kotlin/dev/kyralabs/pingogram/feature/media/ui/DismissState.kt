package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.AppHaptics
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackShift
import dev.kyralabs.pingogram.core.ui.trace.MediaViewerTrace
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.feature.media.ui.zoom.Zoom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * How far the viewer is on its way out (`docs/DESIGN_SYSTEM.md` §5): a predictive back gesture's [backProgress]
 * (0–1), and a swipe down's (or up's) [dragOffset] in pixels. Snapshot state, read in the draw phase by the content
 * ([followingDismiss]) and the background ([fraction]), so following a gesture never recomposes.
 *
 * Once a predictive back gesture completes, its scale moves from the draw phase into the layout ([leftAtScale]), so
 * the media's bounds are where it shows as the container transform takes it back into its bubble. A swipe's offset
 * needs nothing of the kind: the transform starts from the media's position, offset included.
 *
 * In a viewer whose media a flight carries ([flown]), none of that moves the content: every move is written to the
 * flight as the finger's hold ([DismissFlight]), in the frame it happens, and the media's page follows the flight.
 *
 * A profile photo is pulled in every direction, not swiped: [photoPull] then has what [dragOffset] has for others.
 *
 * The finger feels the line from which letting go closes the viewer, or no longer does, as it passes it ([haptics]).
 */
@Stable
internal class DismissState(
    private val haptics: AppHaptics? = null,
) {
    var backProgress by mutableFloatStateOf(0f)
        private set

    var dragOffset by mutableFloatStateOf(0f)
        private set

    /**
     * The scale the content is laid out at ([layoutFollowingDismiss]): 1 until a completed predictive back gesture
     * leaves the viewer, then the scale the gesture left it at, which the draw phase no longer applies.
     */
    var leftAtScale by mutableFloatStateOf(1f)
        private set

    /**
     * Whether the viewer is on its way out: a swipe, a completed back gesture or the back button closed it. The screen
     * stays composed while its exit plays, and nothing closes it a second time meanwhile, which would also leave the
     * screen below it (the conversation).
     */
    var isDismissed by mutableStateOf(false)
        private set

    /** The flight this viewer's media came on, where the viewer has one. */
    var flight: DismissFlight? = null

    /** Whether a flight carries this viewer's media: the finger then holds the flight, not the content. */
    val flown: Boolean get() = flight?.flight?.away != null

    /** The pull of a profile photo; null for chat media and stories, which a vertical swipe moves. */
    var photoPull by mutableStateOf<ProfilePhotoPull?>(null)

    /** Where a swipe or a pull has the content. */
    val dragged: Offset get() = photoPull?.offset ?: Offset(0f, dragOffset)

    /** The size a pull has the content at, as a share of its own. */
    val draggedScale: Float get() = photoPull?.scale ?: 1f

    private var backFromRight = false
    private var releaseVelocity = Offset.Zero

    /** Closes the viewer with [onDismiss], once: nothing after the first. */
    fun dismiss(onDismiss: () -> Unit) {
        if (isDismissed) return
        moved(leaving = true)
        isDismissed = true
        // The route ends the section once the viewer has left the composition (docs/PERFORMANCE.md §9).
        MediaViewerTrace.beginClose()
        onDismiss()
    }

    /** Drives [dragOffset] from a vertical `draggable`. */
    val draggableState =
        DraggableState { delta ->
            dragOffset += delta
            goTo(isPast = swipe.closesFrom(dragOffset))
            moved()
        }

    /** The swipe the finger is on, for where its line is. */
    private var swipe = Swipe()

    /** Whether letting go now, without a fling, closes the viewer. */
    private var isPastLine = false

    /** The finger is on one side of the line or, with [isPast], on the other. */
    private fun goTo(isPast: Boolean) {
        if (isPast != isPastLine) haptics?.perform(AppHapticEffect.Threshold)
        isPastLine = isPast
    }

    private var settling: Job? = null

    /** How far towards gone, 0–1, for a page [height] pixels tall: the background fades out with it. */
    fun fraction(height: Float): Float {
        val swiped = if (height > 0f) abs(dragOffset) / (height * DRAG_FADE_HEIGHT_FRACTION) else 0f
        return maxOf(backProgress, photoPull?.fraction ?: swiped).coerceIn(0f, 1f)
    }

    /**
     * A drag started: it takes over from a content springing back. A swipe is on a page [height] pixels tall, and with
     * [downOnly] closes on the way down alone, as [onDragStopped].
     */
    fun onDragStarted(
        height: Float = 0f,
        downOnly: Boolean = false,
    ) {
        settling?.cancel()
        swipe = Swipe(height, downOnly)
        isPastLine = photoPull?.closesAt(velocity = Offset.Zero) ?: swipe.closesFrom(dragOffset)
    }

    /**
     * A drag ended with [velocity] (pixels per second) on a page [height] pixels tall: [onDismiss] if it went past a
     * [DISMISS_HEIGHT_FRACTION] of the page or was flung on that way, or [onSwipeUp] for an upward one where there is
     * one (a playing video goes into picture-in-picture); else the content springs back on [spec]. With [downOnly]
     * (the stories viewer) only a drag down closes: an upward one springs back.
     */
    fun onDragStopped(
        velocity: Float,
        height: Float,
        spec: AnimationSpec<Float>,
        scope: CoroutineScope,
        onSwipeUp: (() -> Unit)? = null,
        downOnly: Boolean = false,
        onDismiss: () -> Unit,
    ) {
        val farEnough = Swipe(height, downOnly).closesFrom(dragOffset)
        val flung = abs(velocity) > height * FLING_HEIGHTS_PER_SECOND && sign(velocity) == sign(dragOffset)
        val towardsClose = !downOnly || dragOffset > 0f
        if ((farEnough || flung) && towardsClose) {
            releaseVelocity = Offset(0f, velocity)
            dismiss(if (dragOffset < 0 && onSwipeUp != null) onSwipeUp else onDismiss)
        } else {
            settling =
                scope.launch {
                    animate(dragOffset, 0f, initialVelocity = velocity, animationSpec = spec) { value, _ ->
                        dragOffset = value
                        moved()
                    }
                }
        }
    }

    /** A finger on a profile photo moved by [delta] to [touch] ([ProfilePhotoPull.follow]). */
    fun onPulled(
        touch: Offset,
        delta: Offset,
        height: Float,
    ) {
        if (isDismissed) return
        photoPull?.let { pull ->
            pull.follow(touch, delta, height)
            goTo(isPast = pull.closesAt(velocity = Offset.Zero))
        }
        moved()
    }

    /**
     * The finger let a profile photo go at [velocity]: [onDismiss], or the photo springs back on [spec], as it always
     * does where the pull [mayClose] nothing.
     */
    fun onPullStopped(
        velocity: Offset,
        spec: AnimationSpec<Offset>,
        scope: CoroutineScope,
        mayClose: Boolean = true,
        onDismiss: () -> Unit,
    ) {
        val pull = photoPull ?: return
        if (mayClose && pull.closesAt(velocity)) {
            releaseVelocity = velocity
            dismiss(onDismiss)
        } else {
            settling = scope.launch { pull.settle(velocity, spec, ::moved) }
        }
    }

    /** A back gesture, or its return, is at [progress]; [fromRight] says which edge a gesture came from. */
    fun followBack(
        progress: Float,
        fromRight: Boolean = backFromRight,
    ) {
        backProgress = progress
        backFromRight = fromRight
        moved()
    }

    /**
     * A predictive back gesture completed: the content stays at its scale, now through its layout. Not where a flight
     * carries the media: it leaves from the finger's hold.
     */
    fun leaveAtBackScale() {
        if (!flown) leftAtScale = predictiveBackScale(backProgress)
    }

    /**
     * Writes where the finger has the media to the flight that carries it; nothing once the viewer is closing. While a
     * gesture has a zoomed photo, and as the viewer starts [leaving], the hold has the zoom too: the flight draws the
     * photo zoomed then, in the zoom's place, so a zoomed photo shrinks and flies home from what shows of it.
     */
    private fun moved(leaving: Boolean = false) {
        val held = flight?.takeIf { flown && !isDismissed } ?: return
        val backScale = predictiveBackScale(backProgress)
        val aside = predictiveBackShift(backScale, held.backShift) * if (backFromRight) -1 else 1
        val at = dragged
        val scale = backScale * draggedScale
        val gestured = backProgress != 0f || at != Offset.Zero
        val zoom = if (gestured || leaving) held.zoom() else Zoom.Fit
        held.flight.hold =
            MediaFlightHold(
                offset = zoom.pan * scale + Offset(aside + at.x, at.y),
                scale = zoom.scale * scale,
                scrim = 1f - fraction(held.height),
                velocity = releaseVelocity,
                // Towards the shape it has at home, if that is on the screen; else it fades out as it is.
                roundness =
                    held.flight.away
                        ?.takeIf { held.flight.origin(it) != null }
                        ?.let { photoPull?.roundness(it.place) } ?: 0f,
            )
    }

    /** A swipe on a page [height] pixels tall, which closes on the way down alone with [downOnly]. */
    private class Swipe(
        private val height: Float = 0f,
        private val downOnly: Boolean = false,
    ) {
        /** Whether letting go at [offset] is far enough to close; never on a page without a height. */
        fun closesFrom(offset: Float): Boolean =
            height > 0f && (if (downOnly) offset else abs(offset)) > height * DISMISS_HEIGHT_FRACTION
    }

    private companion object {
        /** A drag this far (of the page's height) or more closes the viewer. */
        const val DISMISS_HEIGHT_FRACTION = 0.15f

        /** A fling this fast (page heights per second) or faster closes it from anywhere. */
        const val FLING_HEIGHTS_PER_SECOND = 1.5f

        /** The background is gone once the content is dragged this far (of the page's height). */
        const val DRAG_FADE_HEIGHT_FRACTION = 0.5f
    }
}

@Composable
internal fun rememberDismissState(): DismissState {
    val haptics = LocalAppHaptics.current
    return remember(haptics) { DismissState(haptics) }
}

/**
 * The content following [state]: down to 90% of its size with a predictive back gesture, along Material's
 * back-progress curve ([predictiveBackScale]), and moved with a swipe or a pull; read in the draw phase. Once the
 * gesture left the viewer, its scale is the layout's ([layoutFollowingDismiss]).
 */
internal fun Modifier.followingDismiss(state: DismissState): Modifier =
    graphicsLayer {
        // A flown viewer's media follows its flight, which has the finger's hold.
        if (state.flown) return@graphicsLayer
        val scale = (if (state.leftAtScale < 1f) 1f else predictiveBackScale(state.backProgress)) * state.draggedScale
        scaleX = scale
        scaleY = scale
        translationX = state.dragged.x
        translationY = state.dragged.y
    }

/**
 * The content laid out at [DismissState.leftAtScale] of the space it is given, centered: what [followingDismiss]
 * draws, as layout, so the media's bounds (and with them the start of the container transform) match what shows.
 * Measured anew once, when the gesture completes; unchanged before that.
 */
internal fun Modifier.layoutFollowingDismiss(state: DismissState): Modifier =
    layout { measurable, constraints ->
        val scale = state.leftAtScale
        if (scale >= 1f || !constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        } else {
            val width = (constraints.maxWidth * scale).roundToInt()
            val height = (constraints.maxHeight * scale).roundToInt()
            val placeable = measurable.measure(Constraints.fixed(width, height))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place((constraints.maxWidth - width) / 2, (constraints.maxHeight - height) / 2)
            }
        }
    }

/**
 * Leaves the viewer with system back while [enabled] (`docs/ARCHITECTURE.md`, Navigation: `PredictiveBackHandler` for
 * the media viewer): the gesture's progress goes into [state], and [onBack] runs once it completes, the content
 * staying as small as the gesture left it while the screen leaves ([DismissState.leaveAtBackScale]), and the media
 * shrinking from there into its bubble; without [leaveAtScale] (the stories viewer, which only fades out) it keeps
 * that scale in the draw phase, measured as before. A cancelled gesture springs back on the motion scheme's default
 * spatial spring (`docs/DESIGN_SYSTEM.md` §5.1, Q-22), and a new gesture takes over from that return where it is.
 * [onGestureActive] hears true as a gesture starts and false when it is cancelled; a completed gesture leaves the
 * viewer, so it hears nothing more (the stories viewer pauses its story meanwhile; the media viewer passes nothing).
 */
@Composable
internal fun PredictiveBackDismiss(
    state: DismissState,
    onBack: () -> Unit,
    enabled: Boolean = true,
    leaveAtScale: Boolean = true,
    onGestureActive: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val currentOnBack by rememberUpdatedState(onBack)
    val currentOnGestureActive by rememberUpdatedState(onGestureActive)
    val returning = remember { arrayOfNulls<Job>(1) }
    PredictiveBackHandler(enabled = enabled && !state.isDismissed) { events ->
        // A new gesture: the content follows it from where the last one's return left it.
        returning[0]?.cancel()
        currentOnGestureActive(true)
        try {
            events.collect { event -> state.followBack(event.progress, event.swipeEdge == BackEventCompat.EDGE_RIGHT) }
            if (leaveAtScale) state.leaveAtBackScale()
            state.dismiss(currentOnBack)
        } catch (cancelled: CancellationException) {
            currentOnGestureActive(false)
            // A cancelled gesture, after which this coroutine can no longer animate.
            returning[0] =
                scope.launch {
                    animate(state.backProgress, 0f, animationSpec = settle) { value, _ -> state.followBack(value) }
                }
            throw cancelled
        }
    }
}
