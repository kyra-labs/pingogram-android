package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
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
