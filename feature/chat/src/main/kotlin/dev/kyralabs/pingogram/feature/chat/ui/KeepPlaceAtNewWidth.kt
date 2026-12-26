package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints

/**
 * Keeps the place of the message list, [listState], when its width changes: the phone was rotated, or a pane resized.
 *
 * Every message then has another height, and the list alone would keep how many pixels its newest message on screen is
 * scrolled by: other lines of a post taller than the screen, or other posts once this one is lower than that. The same
 * part of the message stays at the bottom instead, as where a conversation opens again ([EntryScroll.at]).
 *
 * How high the message is now is known only once the list has measured it. So the list measures with the message at the
 * bottom, and scrolls as soon as it is laid out, before the frame is drawn. [indexOf] finds an entry by its key.
 */
internal fun Modifier.keepPlaceAtNewWidth(
    listState: LazyListState,
    indexOf: (key: Any) -> Int,
): Modifier = this then KeepPlaceAtNewWidthElement(listState, indexOf)

private data class KeepPlaceAtNewWidthElement(
    val listState: LazyListState,
    val indexOf: (key: Any) -> Int,
) : ModifierNodeElement<KeepPlaceAtNewWidthNode>() {
    override fun create() = KeepPlaceAtNewWidthNode(listState, indexOf)

    override fun update(node: KeepPlaceAtNewWidthNode) {
        node.listState = listState
        node.indexOf = indexOf
    }
}

private class KeepPlaceAtNewWidthNode(
    var listState: LazyListState,
    var indexOf: (key: Any) -> Int,
) : Modifier.Node(),
    LayoutModifierNode,
    GlobalPositionAwareModifierNode {
    /** The message to scroll back to where it was, once the list is laid out at its new width. */
    private var held: HeldEntry? = null

    /** Whether the list also measures ahead, as in the app's `SharedTransitionLayout`: its layout is of that pass. */
    private var looksAhead = false

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        looksAhead = looksAhead || isLookingAhead
        if (isLookingAhead == looksAhead) hold(constraints.maxWidth)
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    private fun hold(newWidth: Int) =
        Snapshot.withoutReadObservation {
            if (listState.layoutInfo.viewportSize.width != newWidth) {
                // Measured at one more width before it was laid out, the list is still to go where it was at first.
                held = (held ?: scrolledEntry())?.takeIf { indexOf(it.key) >= 0 }
                held?.let { listState.requestScrollToItem(indexOf(it.key)) }
            }
        }

    /** The newest message on screen, if a part of it is below the bottom: otherwise the list keeps its place itself. */
    private fun scrolledEntry(): HeldEntry? =
        listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.offset + it.size > 0 && indexOf(it.key) >= 0 }
            ?.takeIf { it.offset < 0 }
            ?.let { HeldEntry(it.key, EntryScroll(below = -it.offset, height = it.size)) }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val entry = held ?: return
        held = null
        // Not at the bottom, the list went to another message meanwhile, or shows all there is up to the chat's start.
        val size =
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.key == entry.key && it.offset == 0 }
                ?.size ?: return
        listState.dispatchRawDelta(entry.scroll.at(size).toFloat())
    }
}

/** The entry with [key], and how far it was [scroll]ed. */
private class HeldEntry(
    val key: Any,
    val scroll: EntryScroll,
)
