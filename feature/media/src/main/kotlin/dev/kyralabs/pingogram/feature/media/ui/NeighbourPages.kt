package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.rememberEnterSettled
import kotlinx.coroutines.flow.first

/**
 * Whether the pages beside the shown one are composed ahead: once a flown media rests open, and from then on, so
 * that two more pages are not composed in one of the flight's frames; else once the way in has settled. A swipe
 * before that composes the page it turns to, as any swipe past the pages kept ahead.
 */
@Composable
internal fun rememberNeighboursAhead(): Boolean {
    val flight = LocalMediaFlight.current
    if (flight == null || remember(flight) { flight.away == null }) return rememberEnterSettled()
    var rested by remember(flight) { mutableStateOf(false) }
    if (!rested) {
        LaunchedEffect(flight) {
            snapshotFlow { flight.arrived }.first { it }
            rested = true
        }
    }
    return rested
}

/**
 * How many of the pages beside the shown one hold their content: none until [rememberNeighboursAhead]; then, beside
 * a flown media, one, and both a frame later, so that each page is composed in a frame of its own; both at once
 * where nothing flew.
 */
@Composable
internal fun rememberNeighbourPages(): Int {
    val ahead = rememberNeighboursAhead()
    val flight = LocalMediaFlight.current
    val flown = remember(flight) { flight?.away != null }
    var both by remember(flight) { mutableStateOf(!flown) }
    if (ahead && !both) {
        // Written by the composition that holds the first page: the next frame composes the second.
        SideEffect { both = true }
    }
    return when {
        !ahead -> 0
        both -> BOTH_NEIGHBOURS
        else -> 1
    }
}

/**
 * Whether a page waits a frame for its content: one before the shown page ([before]), in the frame the page after
 * got its own ([neighbours] is 1), that never had its content and that no scroll is bringing into view. Until then
 * only a swipe or a page turn composes a page beside the shown one, and it gets its content at once and keeps it.
 */
@Composable
internal fun pageWaits(
    neighbours: Int,
    before: Boolean,
    pagerState: PagerState,
): Boolean {
    val content = remember { PageContent() }
    val waits = before && neighbours == 1 && !content.had && !pagerState.isScrollInProgress
    if (!waits) content.had = true
    return waits
}

/** Whether a page has [had] its content, which it then keeps. */
private class PageContent {
    var had = false
}

/** [rememberNeighbourPages] with both neighbouring pages holding their content. */
private const val BOTH_NEIGHBOURS = 2
