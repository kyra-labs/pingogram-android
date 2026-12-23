package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first

/**
 * The player's surface in a page: a new one for each [key], under the thumbnail while [covered]. A page keeps the
 * surface of a video that has left the player, with its last frame, while it is still on its way out.
 */
@Immutable
internal data class PageSurface(
    val key: Int,
    val covered: Boolean,
)

/**
 * What a page composes for [playback]. When a video that showed a frame leaves the player and [leaving] is given, its
 * surface stays for a frame and for as long as [leaving] says the page is still moving out of view: taking a surface
 * down and putting the next page's up in one frame makes the main thread wait for the RenderThread
 * (docs/PERFORMANCE.md §4). Without [leaving], the surface goes with the playback.
 */
@Composable
internal fun rememberPageSurface(
    playback: VideoPlayback?,
    leaving: State<Boolean>?,
): PageSurface? {
    val hold = remember { SurfaceHold() }
    val surface = hold.next(playback, holds = leaving != null)
    val held = hold.held
    if (held != null && leaving != null) {
        val isLeaving by rememberUpdatedState(leaving)
        LaunchedEffect(hold, held) {
            withFrameNanos { }
            snapshotFlow { isLeaving.value }.first { !it }
            hold.release(held)
        }
    }
    return surface
}

/** Whether the page at index [page] is partly in the viewport of [pagerState] and is not the one [shown]. */
@Composable
internal fun rememberPageLeaving(
    pagerState: PagerState,
    page: Int,
    shown: Boolean,
): State<Boolean> {
    val isShown by rememberUpdatedState(shown)
    return remember(pagerState, page) {
        derivedStateOf {
            val layout = pagerState.layoutInfo
            !isShown &&
                layout.visiblePagesInfo.any {
                    it.index == page &&
                        it.offset < layout.viewportEndOffset &&
                        it.offset + layout.pageSize > layout.viewportStartOffset
                }
        }
    }
}
