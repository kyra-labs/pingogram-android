package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.collections.immutable.ImmutableList

/** The viewer's pages: its [items], the one it is on ([currentIndex]) and where they are among the chat's media. */
@Immutable
internal data class PagerList(
    val items: ImmutableList<MediaItem>,
    val currentIndex: Int,
    val count: MediaCount?,
)

/** The [list] the viewer's pager lays out, and its [pagerState]. */
internal class LaidOutPages(
    val pagerState: PagerState,
    val list: PagerList,
)

/**
 * The viewer's pager state and the list it lays out, which is [list], starting on its current item. When items go in
 * front of the shown page, the pager is moved to that page's new index before it measures them: left to find the
 * page by its key, it composes every page in between. While a swipe or a page turn moves the pager, such a list
 * waits until it rests. Not saved: after a rotation or process death the view model's current item is the page.
 */
@Composable
internal fun rememberLaidOutPages(list: PagerList): LaidOutPages {
    val last = remember { LastLaidOut(list) }
    val counted = remember { mutableStateOf(list) }
    val pagerState = remember { PagerState(currentPage = list.currentIndex) { counted.value.items.size } }
    val before = last.list
    val frontMoved = before.items.firstOrNull()?.messageId != list.items.firstOrNull()?.messageId
    // Read only while a moved list is due, so that a swipe composes this again only then.
    val laidOut = if (frontMoved && pagerState.isScrollInProgress) before else list
    counted.value = laidOut
    // After the composition that takes the list, before the pager measures it.
    SideEffect { last.follow(pagerState, laidOut) }
    return LaidOutPages(pagerState, laidOut)
}

/** The [list] the pager was last given, to tell where the page it shows has gone in the next one. */
private class LastLaidOut(
    var list: PagerList,
) {
    fun follow(
        pagerState: PagerState,
        next: PagerList,
    ) {
        val shownId = list.items.getOrNull(pagerState.currentPage)?.messageId
        val moved = next.items !== list.items
        list = next
        if (!moved || pagerState.isScrollInProgress) return
        val index = next.items.indexOfFirst { it.messageId == shownId }
        if (index >= 0 && index != pagerState.currentPage) {
            pagerState.requestScrollToPage(index, pagerState.currentPageOffsetFraction)
        }
    }
}
