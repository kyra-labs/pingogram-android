package dev.kyralabs.pingogram.feature.chat.ui.translation

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.MessageLiftState
import dev.kyralabs.pingogram.feature.chat.ui.viewport
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.min

/**
 * The bubbles of the conversation's list, [listState], that are changing to a translation or a summary, or back
 * ([BubbleMotion]). The entries around them follow their size as it moves, without a glide of their own ([areRunning]),
 * and the reading position stays ([holdPlace]). While the list is [held] under a message's menu, no new message moves
 * it.
 */
@Stable
internal class BubbleChanges(
    private val listState: LazyListState,
    private val held: () -> Boolean = { false },
) {
    private val running = mutableStateListOf<ShownBubble>()

    /** The bubbles changing now. */
    val bubbles: List<ShownBubble> get() = running

    /** Whether a bubble is changing: each entry reads it, so it changes only as the first starts and the last ends. */
    val areRunning: Boolean by derivedStateOf { running.isNotEmpty() }

    /** Whether the list shows the entry with [key] now, not only keeps it composed. */
    fun isOnScreen(key: Any): Boolean =
        Snapshot.withoutReadObservation { listState.layoutInfo.visibleItemsInfo.any { it.key == key } }

    /** Whether the list rests with the entry with [key] at its end, so that a new one below it rises. */
    fun restAt(key: Any): Boolean =
        Snapshot.withoutReadObservation {
            val newest = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            newest?.key == key && !listState.canScrollBackward && !areRunning && !held()
        }

    /** Counts [bubble] among those changing while [change] runs. */
    suspend fun during(
        bubble: ShownBubble,
        change: suspend () -> Unit,
    ) {
        running += bubble
        try {
            change()
        } finally {
            running -= bubble
        }
    }

    /**
     * A changing bubble grew by [height] in this frame. Under a finger or in a fling the list moves with it, which
     * keeps what is above in place without stopping the scroll; at rest [holdPlace] does.
     */
    fun follow(height: Int) {
        if (listState.isScrollInProgress && listState.canScrollBackward) listState.dispatchRawDelta(height.toFloat())
    }

    /**
     * Before the list measures bubbles at new heights: away from the newest message, the entry at the top of the
     * screen keeps its top edge where it is, as with reactions (`KeepPlaceOnReactions`), so what changes pushes only
     * the newer messages. Where the top entry is the one getting shorter and began above the screen, its lower edge
     * stays instead until all of it shows, so a summary of a long message is never left above the screen.
     */
    fun holdPlace(indexOf: (key: Any) -> Int) {
        // Read in the list's measure, so each step of a height measures it again: all of them, not only the first.
        if (running.count { it.heightChange() != 0 } == 0) return
        Snapshot.withoutReadObservation {
            val layout = listState.layoutInfo
            val top = layout.visibleItemsInfo.lastOrNull { it.offset < layout.viewport && indexOf(it.key) >= 0 }
            val holds = listState.canScrollBackward && !listState.isScrollInProgress
            if (top != null && holds) hold(top, indexOf(top.key), layout)
        }
    }

    private fun hold(
        top: LazyListItemInfo,
        index: Int,
        layout: LazyListLayoutInfo,
    ) {
        val edge = top.offset + top.size
        val above = (edge - layout.viewport).coerceAtLeast(0)
        val shorter = running.find { it.key == top.key }?.shortening() ?: 0
        if (top.index == layout.totalItemsCount - 1) {
            listState.requestScrollToItem(index, -top.offset)
        } else {
            // The reverse layout counts from the bottom: the entry above starts at this one's top edge.
            listState.requestScrollToItem(index + 1, min(above, shorter.coerceAtLeast(0)) - edge)
        }
    }
}

/** The [BubbleChanges] of [listState]'s list, held while a message's menu shows over it ([lift]). */
@Composable
internal fun rememberBubbleChanges(
    listState: LazyListState,
    lift: MessageLiftState,
): BubbleChanges = remember(listState, lift) { BubbleChanges(listState, held = lift::showsMenu) }

/** The [BubbleChanges] of the list a bubble is in; null where changes show at once (the pinned page, a lifted copy). */
internal val LocalBubbleChanges = staticCompositionLocalOf<BubbleChanges?> { null }

/** The index among the list's entries of the item with a key, or -1: [items] after [leadingEntries]. */
@Composable
internal fun rememberEntryIndex(
    items: ImmutableList<ChatItem>,
    leadingEntries: Int,
): (key: Any) -> Int {
    val currentItems by rememberUpdatedState(items)
    val currentLeading by rememberUpdatedState(leadingEntries)
    return remember {
        { key ->
            val index = currentItems.indexOfFirst { it.key == key }
            if (index < 0) index else index + currentLeading
        }
    }
}

/** Has the list keep the reading position while bubbles change ([BubbleChanges.holdPlace]). */
internal fun Modifier.holdPlace(
    changes: BubbleChanges,
    indexOf: (key: Any) -> Int,
): Modifier = this then HoldPlaceElement(changes, indexOf)

private data class HoldPlaceElement(
    val changes: BubbleChanges,
    val indexOf: (key: Any) -> Int,
) : ModifierNodeElement<HoldPlaceNode>() {
    override fun create() = HoldPlaceNode(changes, indexOf)

    override fun update(node: HoldPlaceNode) {
        node.changes = changes
        node.indexOf = indexOf
    }
}

private class HoldPlaceNode(
    var changes: BubbleChanges,
    var indexOf: (key: Any) -> Int,
) : Modifier.Node(),
    LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        changes.holdPlace(indexOf)
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}
