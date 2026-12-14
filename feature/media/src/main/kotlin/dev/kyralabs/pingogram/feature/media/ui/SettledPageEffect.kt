package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState

/**
 * The message id of the page [pagerState] has settled on, as the pager's own layout keys it, which the view model
 * hears of ([MediaViewerEvent.PageSettled]) and [zoom] is reset for. When older media loads in front, the settled
 * page's index moves a frame before [PagerState.settledPage] follows, but its key does not; a swipe moves it in the
 * frame the pager settles. From [items] until the pager has laid its pages out.
 */
@Composable
internal fun rememberSettledPage(
    pagerState: PagerState,
    items: List<MediaItem>,
    zoom: ZoomState,
    onEvent: (MediaViewerEvent) -> Unit,
): State<Long?> {
    val currentItems by rememberUpdatedState(items)
    val currentOnEvent by rememberUpdatedState(onEvent)
    val settled =
        remember(pagerState) {
            derivedStateOf {
                val index = pagerState.settledPage
                val laidOut = pagerState.layoutInfo.visiblePagesInfo.firstOrNull { it.index == index }
                (laidOut?.key as? Long) ?: currentItems.getOrNull(index)?.messageId
            }
        }
    LaunchedEffect(settled, zoom) {
        var settledId: Long? = null
        snapshotFlow { settled.value }.collect { messageId ->
            if (messageId != null && messageId != settledId) {
                settledId = messageId
                zoom.reset()
                currentOnEvent(MediaViewerEvent.PageSettled(messageId))
            }
        }
    }
    return settled
}

/**
 * The viewer's pager state, starting on page [currentIndex], with as many pages as [items]. Not saved: after a
 * rotation or process death the view model's current item is the page to start on.
 */
@Composable
internal fun rememberViewerPagerState(
    currentIndex: Int,
    items: List<MediaItem>,
): PagerState {
    val currentItems by rememberUpdatedState(items)
    return remember { PagerState(currentPage = currentIndex) { currentItems.size } }
}
