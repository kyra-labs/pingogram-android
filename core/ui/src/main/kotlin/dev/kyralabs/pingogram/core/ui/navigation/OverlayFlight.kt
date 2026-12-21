package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHost

/**
 * [flight]'s scrim and still in the overlay host, and the flight given to [navigator], which sends a destination's
 * media off as it navigates to it (`docs/adr/0053-media-viewer-flight.md`). The flight hears whether the screen
 * below, where the bubbles are, is placed ([belowPlaced]): a bubble under an opaque overlay shows nothing.
 */
@Composable
internal fun OverlayFlight(
    navigator: OverlayNavigator,
    flight: MediaFlight,
    belowPlaced: () -> Boolean,
) {
    val placed = rememberUpdatedState(belowPlaced)
    DisposableEffect(navigator, flight) {
        navigator.flight = flight
        flight.origins.placed = { placed.value() }
        onDispose {
            if (navigator.flight === flight) navigator.flight = null
            flight.origins.placed = { true }
        }
    }
    MediaFlightHost(flight)
}
