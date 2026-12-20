package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPage
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaViewerBounds

// The viewer's side of a media's way out of its bubble (docs/adr/0053-media-viewer-flight.md).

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
