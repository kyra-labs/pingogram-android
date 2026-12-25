package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.abs

/**
 * Keeps the entry at the start of the screen where it is when its place among the entries changes by far, as when the
 * messages of a long history are loaded again as one page around it ([ShownMessages]): a lazy list looks for that
 * entry's key only near where it was, and would show whatever is at its old place. Asked for before the list measures
 * the new entries, as [FollowNewestMessage] is. While entries come and go near it, the list does this by itself.
 */
@Composable
internal fun KeepPlaceInNewItems(
    items: ImmutableList<ChatItem>,
    leadingEntries: Int,
    listState: LazyListState,
) {
    SideEffect {
        val first = listState.firstVisibleItemIndex
        val key =
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == first }
                ?.key
        // An entry still in its place, as after most changes, is not looked for.
        if (key == null || items.getOrNull(first - leadingEntries)?.key == key) return@SideEffect
        val index = items.indexOfFirst { it.key == key } + leadingEntries
        val isFar = index >= leadingEntries && abs(index - first) > NEARBY_ENTRIES
        if (isFar) listState.requestScrollToItem(index, listState.firstVisibleItemScrollOffset)
    }
}

/** How far a lazy list surely finds an entry again by its key: it looks 100 entries around the thirty it is among. */
private const val NEARBY_ENTRIES = 50
