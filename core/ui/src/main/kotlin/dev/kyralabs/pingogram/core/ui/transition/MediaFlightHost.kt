package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * What the overlay host always has composed for [flight], between the screens and the overlays: the scrim and, over
 * it, the still ([MediaFlightStandIn]). Both read the flight in the draw phase and draw nothing while it is idle. It
 * also gives the flight its [MediaFlightDriver], with the motion scheme's springs.
 */
@Composable
internal fun MediaFlightHost(
    flight: MediaFlight,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val driver = remember(flight, scope) { MediaFlightDriver(flight, scope) }
    val scheme = MaterialTheme.motionScheme
    val specs =
        remember(scheme) {
            MediaFlightSpecs(
                spatial = scheme.defaultSpatialSpec(),
                scrimIn = scheme.defaultEffectsSpec(),
                scrimOut = scheme.fastEffectsSpec(),
                profile = scheme.profilePictureSpec(),
            )
        }
    val reducedMotion = isReducedMotion()
    SideEffect {
        driver.specs = specs
        driver.reducedMotion = reducedMotion
    }
    DisposableEffect(flight, driver) {
        flight.driver = driver
        onDispose { if (flight.driver === driver) flight.driver = null }
    }
    val scrim = MaterialTheme.colorScheme.scrim
    Spacer(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { driver.bounds = it.boundsInWindow() }
            .drawBehind {
                val alpha = flight.scrim
                if (alpha > 0f) drawRect(scrim, alpha = alpha)
            },
    )
    MediaFlightStandIn(flight, modifier)
}
