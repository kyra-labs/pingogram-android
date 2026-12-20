package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.navigation.NavBackStackEntry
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

/**
 * The alpha [entry] is drawn at, [alpha] until its media has landed. Read as it is drawn: nothing of the overlay is
 * in the frame its media lands in, whenever its content leaves the composition.
 */
internal fun OverlayNavigator.drawnAlpha(
    entry: NavBackStackEntry,
    alpha: Float,
): Float = if (carriage(entry) == OverlayCarriage.Landed) 0f else alpha
