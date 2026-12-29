package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import kotlinx.coroutines.flow.filterIsInstance
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What shows of the lifted message: all of it where it fits its room, else the window of a [tall] one that
 * [MenuLayout] places at the menu's [progress] and the user scrolls. The list scrolls along, so that the message stays
 * over its [row] there; where the list ends, the message goes on alone, then stretches ([overscroll]). Scrolling and
 * the opening menu move it in the layout and draw phases only.
 */
@Stable
internal class LiftedWindow(
    private val row: LiftedRow?,
    val overscroll: OverscrollEffect?,
    val progress: () -> Float,
) : ScrollableState {
    private val scrolling = ScrollableState(::scrollBy)
    private var offset by mutableFloatStateOf(0f)
    private var isSettled = false

    /** The user's drags of the message ([ReportWindowDrags]). */
    val drags = MutableInteractionSource()

    /** The message's own height, however much of it shows. */
    var messageHeight by mutableIntStateOf(0)

    /** The message where it is taller than its room; null where all of it shows. */
    var tall by mutableStateOf<TallMessage?>(null)

    /** Whether the message is taller than its room, for the composition, which [tall] would run in every frame. */
    val isTall: Boolean by derivedStateOf { tall != null }

    /** Whether the message fit its room as the menu opened; null before it is placed. Not observed. */
    var fitted: Boolean? = null
        private set

    /** Whether the menu's opening moves the message or its edges ([MenuLayout]); set as it is placed, not observed. */
    var moved = false

    /** How far the user scrolled the message from where it was lifted, in pixels toward its end. */
    val scrolled: Float get() = tall?.let { offset.coerceIn(it.scrollStart, it.scrollEnd) } ?: 0f

    /** How far down the list moved the message's row since it was lifted. */
    val rowMoved: Int get() = row?.moved() ?: 0

    val range: ScrollAxisRange =
        ScrollAxisRange(
            value = { scrolled - (tall?.scrollStart ?: 0f) },
            maxValue = { tall?.run { scrollEnd - scrollStart } ?: 0f },
        )

    override val isScrollInProgress: Boolean get() = scrolling.isScrollInProgress
    override val canScrollForward: Boolean get() = tall?.let { scrolled < it.scrollEnd } == true
    override val canScrollBackward: Boolean get() = tall?.let { scrolled > it.scrollStart } == true

    override suspend fun scroll(
        scrollPriority: MutatePriority,
        block: suspend ScrollScope.() -> Unit,
    ) {
        val scroll: suspend () -> Unit = { scrolling.scroll(scrollPriority, block) }
        if (row == null) scroll() else row.scrolling(scrollPriority, scroll)
    }

    override fun dispatchRawDelta(delta: Float): Float = scrolling.dispatchRawDelta(delta)

    /** Remembers whether the message [fits] its room when it is first placed ([fitted]). */
    fun noteFit(fits: Boolean) {
        if (fitted == null) fitted = fits
    }

    /** The message's top in its room. */
    fun top(): Int = tall?.run { topNow() - room.top } ?: 0

    /** What shows of it now, from its room's top; of a message that fits, its [height]. */
    fun clip(height: Float): ClosedFloatingPointRange<Float> {
        val tall = tall ?: return 0f..height
        val window = tall.window(progress(), scrolled)
        return (window.top - tall.room.top).toFloat()..(window.bottom - tall.room.top).toFloat()
    }

    /** How many pixels of the message are past the top edge of what shows of it. */
    fun above(): Int = tall?.run { window(progress(), scrolled).top - topNow() } ?: 0

    /** How much of it is past the bottom edge, as [above]. */
    fun below(): Int = tall?.run { topNow() + whole.height - window(progress(), scrolled).bottom } ?: 0

    private fun TallMessage.topNow() = top(progress(), scrolled, rowMoved)

    /** Leaves the message where the user scrolled it as the menu closes: the list goes under it as far as it can. */
    fun settle() {
        isSettled = true
        if (offset != 0f) tall?.let { row?.scrollBy(it.behind(scrolled, rowMoved)) }
    }

    private fun scrollBy(delta: Float): Float {
        val message = tall?.takeUnless { isSettled } ?: return 0f
        val before = scrolled
        offset = (before + delta).coerceIn(message.scrollStart, message.scrollEnd)
        val pixels = offset.roundToInt() - before.roundToInt()
        // The list goes as far, and catches up at the same pace where the pressed line's way into the room left it.
        val behind = message.behind(offset, rowMoved) - pixels
        row?.scrollBy(pixels + behind.coerceIn(-abs(pixels), abs(pixels)))
        return offset - before
    }
}

/**
 * What the copy of the message lifted at [anchor] shows through. [lift] knows it from the frame that first draws the
 * copy to the one it is gone in, however the menu closes, for the message's row ([MessageLiftState.standsInFor]).
 */
@Composable
internal fun rememberLiftedWindow(
    motion: MenuMotion,
    anchor: LiftAnchor,
    lift: MessageLiftState,
): LiftedWindow {
    val overscroll = rememberOverscrollEffect()
    val window = remember(motion, anchor) { LiftedWindow(anchor.row, overscroll) { motion.move.value } }
    DisposableEffect(lift, window) {
        lift.copy = window
        onDispose { lift.copy = null }
    }
    return window
}

/**
 * Each time the user starts dragging a message taller than its room, and the list with it: reports it as a drag of
 * the list ([PinnedEvent.ListDragged]), so the pinned messages bar follows the screen again ([ReportListDrags]).
 */
@Composable
internal fun ReportWindowDrags(
    window: LiftedWindow,
    onEvent: (ChatEvent) -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(window) {
        window.drags.interactions
            .filterIsInstance<DragInteraction.Start>()
            .collect { if (window.tall != null) currentOnEvent(PinnedEvent.ListDragged) }
    }
}

/** Drags, flings and the mouse wheel scroll [window] while [enabled]. */
@Composable
internal fun Modifier.scrollsWindow(
    window: LiftedWindow,
    enabled: Boolean,
): Modifier =
    scrollable(
        state = window,
        orientation = Orientation.Vertical,
        overscrollEffect = window.overscroll,
        enabled = enabled,
        reverseDirection =
            ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, Orientation.Vertical, false),
        interactionSource = window.drags,
    )

/**
 * Shows the content through [window], at [alpha], which is read in the draw phase: clipped at the window's edges
 * above and below, fading out there by [edge] where it goes on, with [scrolling] on what shows ([scrollsWindow]).
 */
internal fun Modifier.liftedWindow(
    window: LiftedWindow,
    scrolling: Modifier,
    edge: SoftEdge,
    alpha: () -> Float,
): Modifier =
    clipToWindow(window)
        .fadeInWindow(window, edge, alpha)
        .overscroll(window.overscroll)
        .then(scrolling)
        .semantics {
            isTraversalGroup = true
            verticalScrollAxisRange = window.range
        }.layout { measurable, constraints ->
            val message = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
            window.messageHeight = message.height
            layout(message.width, constraints.constrainHeight(message.height)) {
                message.placeWithLayer(0, window.top())
            }
        }

/** Cuts the content, and what takes its touches, at [window]'s edges; to the sides its shadows still show. */
private fun Modifier.clipToWindow(window: LiftedWindow): Modifier =
    graphicsLayer {
        val shown = window.clip(size.height)
        val edges = Rect(-size.width, shown.start, 2 * size.width, shown.endInclusive)
        shape = WindowEdges(edges)
        clip = true
    }

/**
 * Draws the content at [alpha], fading out by [edge] where it goes on past [window], in a layer of its own as large as
 * that, which is not always this node's size.
 */
private fun Modifier.fadeInWindow(
    window: LiftedWindow,
    edge: SoftEdge,
    alpha: () -> Float,
): Modifier =
    drawWithCache {
        val paint = Paint()
        onDrawWithContent {
            val opacity = alpha()
            val above = window.above()
            val below = window.below()
            if (opacity >= 1f && above <= 0 && below <= 0) return@onDrawWithContent drawContent()
            if (opacity <= 0f) return@onDrawWithContent
            val shown = window.clip(size.height)
            val layer = Rect(-size.width, shown.start, 2 * size.width, shown.endInclusive)
            paint.alpha = opacity
            drawIntoCanvas { canvas ->
                canvas.withSaveLayer(layer, paint) {
                    drawContent()
                    // Nothing yet in the list, so that the copy looks like its message there.
                    soften(edge, layer, above.toFloat(), below.toFloat(), grown = window.progress())
                }
            }
        }
    }

/** What a lifted message's window cuts out of it: [edges], which may reach beyond the element it clips. */
private data class WindowEdges(
    private val edges: Rect,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rectangle(edges)
}
