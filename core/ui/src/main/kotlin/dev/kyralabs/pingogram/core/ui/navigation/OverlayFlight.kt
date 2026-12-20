package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHost

/**
 * [flight]'s scrim and still in the overlay host, and the flight given to [navigator], which sends a destination's
 * media off as it navigates to it (`docs/adr/0053-media-viewer-flight.md`).
 */
@Composable
internal fun OverlayFlight(
    navigator: OverlayNavigator,
    flight: MediaFlight,
) {
    DisposableEffect(navigator, flight) {
        navigator.flight = flight
        onDispose { if (navigator.flight === flight) navigator.flight = null }
    }
    MediaFlightHost(flight)
}
