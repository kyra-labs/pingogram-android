package dev.kyralabs.pingogram.core.ui.navigation

import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHost
import dev.kyralabs.pingogram.core.ui.transition.MediaPageShift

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

/**
 * The [content] of an overlay its media's flight carries in, composed in slices ([SlicedContent]). The content's own
 * back handler is in the tree only once every slice is composed, so until the content is placed the overlay takes
 * system back itself, from its first frame: [entry] leaves, its media flying back to its bubble, the screen below
 * hears nothing of it, and what is left of the content is not composed. From then on back is the content's.
 */
@Composable
internal fun CarriedContent(
    navigator: OverlayNavigator,
    entry: NavBackStackEntry,
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    // Not state: the frame the content is placed in is one of its flight's, which compose nothing.
    val placed = remember { booleanArrayOf(false) }
    val back =
        remember(navigator, entry) {
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigator.popBackStack(entry, savedState = false)
                }
            }
        }
    SideEffect { back.isEnabled = visible && !placed[0] }
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(dispatcher, lifecycleOwner, back) {
        dispatcher?.addCallback(lifecycleOwner, back)
        onDispose { back.remove() }
    }
    // Left before it was placed, nothing of it was ever shown: the rest is not composed for an overlay on its way out.
    if (visible || placed[0]) {
        SlicedContent(
            onPlaced = {
                placed[0] = true
                back.isEnabled = false
            },
            content = content,
        )
    }
}

/** [entry] left the composition: nothing is kept of its flight, and Navigation hears of an entry that left early. */
@Composable
internal fun ForgetWhenLeft(
    navigator: OverlayNavigator,
    entry: NavBackStackEntry,
) {
    DisposableEffect(entry) {
        // Left before its transition ended (e.g. the whole back stack replaced): Navigation still hears of it.
        onDispose {
            val onBackStack =
                navigator.navigatorState.value
                    ?.backStack
                    ?.value
                    .orEmpty()
            if (entry !in onBackStack) navigator.onTransitionComplete(entry)
            navigator.forget(entry)
        }
    }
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
 * half the space its parent gives it. [shift] hears of it as the content is placed there.
 */
internal fun Modifier.landingOut(shift: MediaPageShift): Modifier =
    clearAndSetSemantics {}
        .focusProperties { canFocus = false }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                // Told as it is placed: a page that asks where it is has the shift with the position it goes with.
                shift.px = LANDING_SHIFT_PX
                placeable.place(LANDING_SHIFT_PX, 0)
            }
        }.drawWithContent { translate(left = -LANDING_SHIFT_PX.toFloat()) { this@drawWithContent.drawContent() } }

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
    val unplaced = { !navigator.belowPlaced(cover, flown) }
    if (flown == null) return placedUnless(unplaced)
    return placedUnless(unplaced).drawnUnless { cover?.hidesBelow == true && navigator.carriage(flown) != null }
}

/**
 * Whether the screen below [cover] is placed: always, unless the overlay hides it, and even then under the one
 * overlay the flight carried in ([flown]). Its bubbles are a flight's ends only while it is.
 */
internal fun OverlayNavigator.belowPlaced(
    cover: OverlayCover?,
    flown: NavBackStackEntry?,
): Boolean = cover?.hidesBelow != true || (flown != null && carriage(flown) != null)
