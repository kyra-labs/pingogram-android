package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.material3.carousel.CarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/**
 * Brings the photo that the viewer over the profile shows into the carousel's view ([state], [items]), so it flies home
 * to its own place as the viewer closes (`docs/adr/0053-media-viewer-flight.md`, decision 12). At once, as the viewer
 * covers the page; never the page itself, and never for the photo that was tapped, which is where it was. A photo the
 * carousel has not loaded yet comes into view once it has.
 */
@Composable
internal fun CarouselFollowsViewer(
    state: CarouselState,
    items: ImmutableList<ProfilePhotoItem>,
) {
    val flight = LocalMediaFlight.current ?: return
    val userId = LocalMediaFlightChat.current
    val loaded by rememberUpdatedState(items)
    LaunchedEffect(flight, userId, state) {
        var last: MediaFlightKey? = null
        snapshotFlow { flight.away?.takeIf { flight.phase != MediaFlightPhase.Closing && it.chatId == userId } }
            .collectLatest { shown ->
                val paged = last != null
                last = shown
                if (paged && shown?.place == MediaFlightPlace.ProfileCarousel) {
                    val index = snapshotFlow { loaded.indexOfFirst { it.id == shown.mediaId } }.first { it >= 0 }
                    state.scrollToItem(index)
                }
            }
    }
}
