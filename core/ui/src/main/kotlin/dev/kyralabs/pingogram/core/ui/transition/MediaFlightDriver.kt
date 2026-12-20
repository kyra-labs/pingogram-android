package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Rect
import dev.kyralabs.pingogram.core.ui.trace.OverlayTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/**
 * Starts and ends [flight]'s runs for the host that owns it: it has what a flight needs and a tap does not, the
 * [scope] the springs run in, the motion scheme's [specs], the host's [bounds] in the window and whether motion is
 * reduced. Main thread only.
 */
internal class MediaFlightDriver(
    private val flight: MediaFlight,
    private val scope: CoroutineScope,
) {
    var specs: MediaFlightSpecs? = null
    var reducedMotion = false
    var bounds = Rect.Zero
    private var run: Job? = null

    /**
     * Sends message [messageId]'s media off to the viewer, in the caller's frame: the still is the bubble's picture
     * where the bubble shows it, and the spring has started when this returns. False, and nothing changed, without a
     * bubble that shows it or with reduced motion: the viewer then comes in as any overlay.
     */
    fun depart(messageId: Long): Boolean {
        val origin = flight.origins[messageId]?.takeUnless { reducedMotion }
        val specs = specs
        val leaves = origin != null && specs != null && origin.end() != null
        if (origin != null && specs != null && leaves) {
            run?.cancel()
            flight.page = null
            flight.still = origin.picture()
            flight.away = messageId
            OverlayTrace.begin(OverlayTrace.ENTER)
            // Undispatched: the flight is on its way before the frame of the tap is drawn.
            run =
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    flight.open(
                        bubble = { flight.origins[messageId]?.end() },
                        viewer = { flight.page?.end() ?: flight.origins[messageId]?.end()?.fittedIn(bounds) },
                        specs = specs,
                    )
                    OverlayTrace.end(OverlayTrace.ENTER)
                }
        }
        return leaves
    }

    /** Ends the flight where it is: the bubble draws its media again at once, and the scrim is gone. */
    fun drop() {
        if (flight.away == null) return
        flight.away = null
        flight.still = null
        flight.page = null
        OverlayTrace.end(OverlayTrace.ENTER)
        val running = run
        run = null
        scope.launch {
            running?.cancelAndJoin()
            flight.reset()
        }
    }
}
