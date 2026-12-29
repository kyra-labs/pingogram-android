package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.abs

/**
 * Keeps the messages on screen where they are as others come and go below them. A lazy list does so by itself,
 * following the key of its first visible entry, but not
 *
 * - when that entry is now far from where it was, as when the messages of a long history load again as one page around
 *   it ([ShownMessages]);
 * - when that entry is the state of newer pages ([NEWER_KEY]): the page comes in above it, and the list would skip to
 *   the page's end. The message above it is followed instead.
 *
 * Asked for before the list measures the new entries, as [FollowNewestMessage] is.
 */
@Composable
internal fun KeepPlaceInNewItems(
    items: ImmutableList<ChatItem>,
    leadingEntries: Int,
    listState: LazyListState,
) {
    SideEffect {
        val first = listState.firstVisibleItemIndex
        val entry =
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index >= first && it.key != NEWER_KEY }
        // An entry still in its place, as after most changes, is not looked for.
        if (entry == null || items.getOrNull(entry.index - leadingEntries)?.key == entry.key) return@SideEffect
        val index = items.indexOfFirst { it.key == entry.key } + leadingEntries
        val isFollowed = entry.index == first && abs(index - first) <= NEARBY_ENTRIES
        if (index >= leadingEntries && !isFollowed) listState.requestScrollToItem(index, -entry.offset)
    }
}

/** How far a lazy list surely finds an entry again by its key: it looks 100 entries around the thirty it is among. */
private const val NEARBY_ENTRIES = 50
