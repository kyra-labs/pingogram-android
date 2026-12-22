package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPage
import dev.kyralabs.pingogram.core.ui.transition.rememberEnterSettled
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaViewerBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.Zoom
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import kotlinx.coroutines.flow.first

// The viewer's side of a media's way out of its bubble and back (docs/adr/0053-media-viewer-flight.md).

/**
 * Tells the flight which message the viewer shows, [messageId], once it rests open: the media that is away from its
 * bubble, and the bubble a closing flight lands on, is the one of the page the person swiped to.
 */
@Composable
internal fun FlightFollowsPage(messageId: Long?) {
    val flight = LocalMediaFlight.current
    // Read here, so that a page shown while the flight was still opening is told once it rests.
    if (flight != null && messageId != null && flight.phase == MediaFlightPhase.Open) {
        SideEffect {
            val away = flight.away
            // The same chat: the viewer pages within the conversation it was opened from.
            if (away != null && away.messageId != messageId) flight.away = away.copy(messageId = messageId)
        }
    }
}

/**
 * [content] at the alpha of what fades with a flight's scrim ([MediaFlight.fade]), read in the draw phase and
 * multiplied into each draw, with no buffer; as it is without a flight.
 */
@Composable
internal fun FadingWithFlight(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val flight = LocalMediaFlight.current
    val fading =
        if (flight == null) {
            modifier
        } else {
            modifier.graphicsLayer {
                alpha = flight.fade
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
        }
    Box(fading, content = content)
}

/**
 * What a [DismissState] needs to write the finger's hold to the [flight] that carries the viewer's media: the page's
 * [height] in pixels, which the scrim fades over, and how far aside a back gesture moves the media at most
 * ([backShift], in pixels), and the shown photo's [zoom] as it is now.
 */
internal class DismissFlight(
    val flight: MediaFlight,
    val height: Float,
    val backShift: Float,
    val zoom: () -> Zoom = { Zoom.Fit },
)

/**
 * The media viewer's [DismissState]: it writes its gestures to the viewer's flight, where there is one, as the
 * finger's hold, with the shown photo's [zoom]. The viewer fills the window, so the page is the window's size: a back
 * gesture moves the media aside by up to a twentieth of its width less a margin, which its scale then leaves between
 * it and the window's edge.
 */
@Composable
internal fun rememberViewerDismissState(zoom: ZoomState): DismissState {
    val dismiss = rememberDismissState()
    val flight = LocalMediaFlight.current
    val window = LocalWindowInfo.current.containerSize
    val margin = with(LocalDensity.current) { MaterialTheme.spacing.small.toPx() }
    SideEffect {
        val backShift = (window.width / BACK_SHIFT_WINDOW_PARTS - margin).coerceAtLeast(0f)
        dismiss.flight = flight?.let { DismissFlight(it, window.height.toFloat(), backShift) { zoom.zoom } }
    }
    return dismiss
}

/** A back gesture moves the media aside by at most the window's width over this, less a margin. */
private const val BACK_SHIFT_WINDOW_PARTS = 20f

/** Whether the viewer's media is on its way back to its bubble: the system bars are asked back from that frame. */
@Composable
internal fun isFlightLanding(): Boolean = LocalMediaFlight.current?.phase == MediaFlightPhase.Closing

/**
 * The viewer's background: the theme's `scrim`, fading as a gesture closes the viewer (on a page [height] pixels
 * tall). Nothing while a media is on its flight: the flight's scrim is under it then, which the host draws below the
 * flying still (`docs/adr/0053-media-viewer-flight.md`).
 */
@Composable
internal fun BoxScope.ViewerScrim(
    dismiss: DismissState,
    height: Float,
) {
    val scrim = MaterialTheme.colorScheme.scrim
    val flight = LocalMediaFlight.current
    Box(
        Modifier.matchParentSize().drawBehind {
            if (flight?.away == null) drawRect(scrim, alpha = 1f - dismiss.fraction(height))
        },
    )
}

/**
 * How the media of message [messageId] comes from its bubble: with a flight, this box is where the flight ends and
 * follows it in its draw phase (`docs/adr/0053-media-viewer-flight.md`); without one it [shares] its bounds with the
 * bubble.
 */
@Composable
internal fun Modifier.arrivingFromBubble(
    messageId: Long,
    shares: Boolean,
): Modifier =
    if (LocalMediaFlight.current != null) {
        mediaFlightPage(messageId)
    } else {
        sharedMediaViewerBounds(messageId, enabled = shares)
    }

/** Whether the viewer hides the screen below: nothing drags it away, and a flown media's scrim is whole. */
@Composable
internal fun rememberOpaque(
    dismiss: DismissState,
    height: Float,
    flight: MediaFlight?,
): () -> Boolean =
    remember(dismiss, height, flight) {
        { dismiss.fraction(height) == 0f && flight?.coversBelow != false }
    }

/** Marks the way in as ended: for a flown viewer when its flight is open, not as it is composed. */
internal fun Modifier.settledTag(flight: MediaFlight?): Modifier =
    if (flight?.arrived != false) testTag(MEDIA_VIEWER_SETTLED_TEST_TAG) else this

/**
 * Whether the viewer shows all it has: at once where its media is away on a flight, which composes the screen beside
 * its frames and fades the controls with its scrim; else once the way in has settled ([rememberEnterSettled]).
 */
@Composable
internal fun rememberViewerEntered(): Boolean {
    val flight = LocalMediaFlight.current
    val flown = remember(flight) { flight?.away != null }
    return flown || rememberEnterSettled()
}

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
