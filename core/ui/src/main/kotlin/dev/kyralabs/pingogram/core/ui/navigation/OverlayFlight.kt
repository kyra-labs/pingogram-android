package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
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

/**
 * An overlay going out whose media flies back to its bubble: drawn exactly where it was, under its flight, and
 * out of every touch's way. Its content is placed [LANDING_SHIFT_PX] to the side, where no touch lands, and drawn
 * that far back; a node that only reports no size leaves its content in reach of touches, and moved by
 * half the space its parent gives it.
 */
internal val LandingOut =
    Modifier
        .clearAndSetSemantics {}
        .focusProperties { canFocus = false }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(LANDING_SHIFT_PX, 0) }
        }.drawWithContent { translate(left = -LANDING_SHIFT_PX.toFloat()) { this@drawWithContent.drawContent() } }

/** How far to the side a leaving overlay's content is placed while its media lands ([LandingOut]); 0 otherwise. */
internal fun landingShift(
    visible: Boolean,
    carriage: OverlayCarriage?,
): Int = if (!visible && carriage != null) LANDING_SHIFT_PX else 0

/** Farther than any window is wide, and small enough that positions keep a fraction of a pixel. */
private const val LANDING_SHIFT_PX = 1 shl 16

/**
 * The screen below while the overlay over it hides it ([cover]): not placed, as under any overlay. Where that overlay
 * is the only one and the host's flight carried it in ([flown], the overlay), placed still and drawn at alpha 0, so
 * the media's way back uncovers it with nothing to lay out or record again.
 */
internal fun Modifier.belowCovered(
    cover: OverlayCover?,
    flown: NavBackStackEntry?,
    navigator: OverlayNavigator,
): Modifier {
    val hidden = { cover?.hidesBelow == true }
    if (flown == null) return placedUnless(hidden)
    val carried = { navigator.carriage(flown) != null }
    return placedUnless { hidden() && !carried() }.drawnUnless { hidden() && carried() }
}
