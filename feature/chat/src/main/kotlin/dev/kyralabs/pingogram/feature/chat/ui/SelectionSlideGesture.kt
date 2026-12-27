package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Selects the messages of [list], which shows [items], as a finger slides over them (`docs/DESIGN_SYSTEM.md` §6
 * "Selection mode"): the row it was held on starts it ([SelectionSlideNode.start]), and from then on the list follows
 * the finger, as that row may scroll away. Near an end of what the list shows, the list scrolls along.
 */
internal fun Modifier.slidesSelection(
    list: LazyListState,
    items: ImmutableList<ChatItem>,
    onEvent: (ChatEvent) -> Unit,
): Modifier = this then SelectionSlideElement(list, items, onEvent)

/** The list this row is in where a finger slides over its messages to select them ([slidesSelection]), or null. */
internal fun DelegatableNode.slidingList(): SelectionSlideNode? =
    findNearestAncestor(SelectionSlideKey) as? SelectionSlideNode

private object SelectionSlideKey

private data class SelectionSlideElement(
    val list: LazyListState,
    val items: ImmutableList<ChatItem>,
    val onEvent: (ChatEvent) -> Unit,
) : ModifierNodeElement<SelectionSlideNode>() {
    override fun create() = SelectionSlideNode(list, items, onEvent)

    override fun update(node: SelectionSlideNode) {
        node.list = list
        node.items = items
        node.onEvent = onEvent
    }
}

internal class SelectionSlideNode(
    var list: LazyListState,
    var items: ImmutableList<ChatItem>,
    var onEvent: (ChatEvent) -> Unit,
) : DelegatingNode(),
    CompositionLocalConsumerModifierNode,
    TraversableNode {
    override val traverseKey: Any get() = SelectionSlideKey

    /** How far down the list the finger is. */
    private var finger = 0f
    private var slide: Slide? = null
    private var scrolling: Job? = null

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    // Before the rows see it: the finger's place is known as one of them starts a slide.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    finger = down.position.y
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.firstOrNull { it.id == down.id }?.let { moveTo(it.position.y) }
                        if (slide != null) event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    end()
                }
            },
        )
    }

    override fun onDetach() = end()

    /** Starts with the message at [windowPosition], where a finger was held on its row. */
    fun start(windowPosition: Offset) {
        val entry = entryAt(requireLayoutCoordinates().windowToLocal(windowPosition).y) ?: return
        currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.LongPress)
        slide = Slide(from = entry.key, startedAt = finger)
        slideTo(entry.key)
    }

    private fun moveTo(y: Float) {
        finger = y
        val slide = slide ?: return
        // Held, a finger is never quite still, and starting selection mode may move the rows under it.
        if (abs(y - slide.startedAt) > currentValueOf(LocalViewConfiguration).touchSlop) slide.hasMoved = true
        if (!slide.hasMoved) return
        entryAt(y)?.let { slideTo(it.key) }
        scrollAtEdge()
    }

    private fun slideTo(key: Any) {
        val slide = slide?.takeIf { it.at != key } ?: return
        val passed = items.messagesBetween(slide.from, key) ?: return
        val isFirst = slide.at == null
        slide.at = key
        if (passed != slide.passed) {
            slide.passed = passed
            if (!isFirst) currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.SegmentTick)
            onEvent(SelectionEvent.Slide(passed))
        }
    }

    private fun end() {
        if (slide == null) return
        slide = null
        scrolling?.cancel()
        onEvent(SelectionEvent.SlideEnd)
    }

    /** Scrolls the list while the finger is at one of its ends ([edgeSpeed]), selecting what comes under it. */
    private fun scrollAtEdge() {
        if (scrolling?.isActive == true || edgeSpeed() == 0f) return
        scrolling =
            coroutineScope.launch {
                list.scroll(MutatePriority.UserInput) {
                    var last = withFrameNanos { it }
                    while (slide != null && edgeSpeed() != 0f) {
                        val now = withFrameNanos { it }
                        scrollBy(edgeSpeed() * (now - last) / NANOS_PER_SECOND)
                        last = now
                        entryAt(finger)?.let { slideTo(it.key) }
                    }
                }
            }
    }

    /**
     * How fast the list scrolls, in pixels a second, toward its end or, below 0, its start: the further the finger is
     * into an edge, as high as a finger's target, the faster; 0 between the two edges.
     */
    private fun edgeSpeed(): Float {
        val layout = list.layoutInfo
        val height = layout.viewportSize.height
        val top = if (layout.reverseLayout) layout.afterContentPadding else layout.beforeContentPadding
        val bottom = height - if (layout.reverseLayout) layout.beforeContentPadding else layout.afterContentPadding
        val target = currentValueOf(LocalViewConfiguration).minimumTouchTargetSize.height
        val edge = with(requireDensity()) { target.toPx() }.coerceAtMost((bottom - top) / EDGES_MAX_SHARE)
        val up = (top + edge - finger).coerceAtLeast(0f) - (finger - (bottom - edge)).coerceAtLeast(0f)
        return (if (layout.reverseLayout) up else -up) * EDGE_SPEED
    }

    /**
     * The entry of [items] that [y] is in, or the one nearest to it on screen, also over a row of the list's own, such
     * as the one that loads older messages; null in an empty list.
     */
    private fun entryAt(y: Float): LazyListItemInfo? {
        val layout = list.layoutInfo
        return layout.visibleItemsInfo
            .filter { entry -> items.any { it.key == entry.key } }
            .minByOrNull { entry ->
                val top = layout.topOf(entry)
                maxOf(top - y, y - (top + entry.size - 1), 0f)
            }
    }

    /** A slide [from] the entry the finger was held on, [startedAt] so far down the list. */
    private class Slide(
        val from: Any,
        val startedAt: Float,
    ) {
        var hasMoved = false

        /** The entry the finger is at, and the messages from the first one to it. */
        var at: Any? = null
        var passed: List<Long> = emptyList()
    }

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000f

        /** The list's speed: this many times the finger's way into the edge, each second. */
        const val EDGE_SPEED = 12f

        /** In a short window an edge takes no more than this part of it. */
        const val EDGES_MAX_SHARE = 4f
    }
}

/**
 * The ids of the messages between the entries [from] and [to], both included, starting at [from]; null where one is
 * not among these items. A message shown as a line for its muted word is left out: the user has not seen what it says.
 */
private fun List<ChatItem>.messagesBetween(
    from: Any,
    to: Any,
): List<Long>? {
    val start = indexOfFirst { it.key == from }
    val end = indexOfFirst { it.key == to }
    if (start < 0 || end < 0) return null
    val range = if (start <= end) start..end else start downTo end
    return range.mapNotNull { index -> (this[index] as? ChatItem.Bubble)?.takeUnless { it.isMuted }?.id }
}
