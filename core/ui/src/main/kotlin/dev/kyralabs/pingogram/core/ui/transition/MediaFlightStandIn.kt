package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * The still that flies while no page draws the media: [flight]'s picture ([MediaFlight.still]) at the flight's frame,
 * over the whole host. It reads the flight in the draw phase only, so a flight composes and measures nothing here, and
 * it draws nothing while there is no flight.
 */
@Composable
internal fun MediaFlightStandIn(
    flight: MediaFlight,
    modifier: Modifier = Modifier,
) {
    val follower = remember { MediaFlightFollower() }
    Spacer(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { follower.origin = it.positionInWindow() }
            .drawBehind {
                val still = flight.still
                if (still != null) {
                    with(follower) {
                        draw(flight) { picture, alpha ->
                            translate(picture.left, picture.top) {
                                scale(picture.width / still.width, picture.height / still.height, Offset.Zero) {
                                    drawImage(still, alpha = alpha)
                                }
                            }
                        }
                        ride(flight)
                    }
                }
            },
    )
}
