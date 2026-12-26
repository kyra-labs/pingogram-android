package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Rect

/**
 * The row of a lifted message in its [list], for the message's menu: the row at [bounds] in the window as it is
 * lifted, and where the list shows its messages in the window now ([viewport]).
 */
@Stable
internal class LiftedRow(
    private val list: LazyListState,
    bounds: Rect,
    val viewport: () -> Rect?,
    listTop: Float,
) {
    private val key: Any?
    private val liftedAt: Int
    private var lastAt: Int

    init {
        val layout = list.layoutInfo
        val middle = bounds.center.y - listTop
        val entry = layout.visibleItemsInfo.find { middle >= layout.topOf(it) && middle < layout.topOf(it) + it.size }
        key = entry?.key
        liftedAt = entry?.let(layout::topOf) ?: 0
        lastAt = liftedAt
    }

    /** How far down the list moved the row since it was lifted, in pixels; as last seen where the row is gone. */
    fun moved(): Int {
        val layout = list.layoutInfo
        layout.visibleItemsInfo.find { it.key == key }?.let { lastAt = layout.topOf(it) }
        return lastAt - liftedAt
    }
}

/** How far below the list's top edge [entry] starts, in pixels; less than 0 above it. */
private fun LazyListLayoutInfo.topOf(entry: LazyListItemInfo): Int {
    val start = entry.offset - viewportStartOffset
    return if (reverseLayout) viewportSize.height - start - entry.size else start
}
