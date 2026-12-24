package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filterNotNull

/**
 * While [enabled], asks for the next page ([onLoadMore]) whenever the end of [listState]'s list comes near, and again
 * when a page leaves it near: one that added entries, or, where [pages] counts the pages loaded, one that added none
 * the list shows. After a failed page the end has to come near once more.
 */
@Composable
fun LoadMoreEffect(
    listState: LazyListState,
    enabled: Boolean,
    pages: Int = 0,
    onLoadMore: () -> Unit,
) {
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState, enabled, pages) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            // The entry count, so that a page that leaves the end near asks again.
            layout.totalItemsCount.takeIf { it > 0 && lastVisible >= it - 1 - LOAD_MORE_THRESHOLD }
        }.filterNotNull().collect { currentOnLoadMore() }
    }
}

/** How many entries before the end the next page is asked for. */
private const val LOAD_MORE_THRESHOLD = 10
