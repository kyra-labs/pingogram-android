package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.focus.requestFocus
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
                    // Both ends follow the message that is away: the viewer may page to another before it closes.
                    flight.open(
                        bubble = { awayOrigin()?.end() },
                        viewer = { flight.page?.end() ?: awayOrigin()?.end()?.fittedIn(bounds) },
                        specs = specs,
                    )
                    OverlayTrace.end(OverlayTrace.ENTER)
                }
        }
        return leaves
    }

    /**
     * Sends the media that is away back to the bubble of its message, from where it is, and calls [onLanded] in the
     * frame the flight ends: the bubble draws its own media again from the landing. Keyboard focus goes to that
     * bubble now. False, and the flight just ends ([drop]), without a bubble that shows that message or with reduced
     * motion: the viewer then goes out as any overlay.
     */
    fun land(onLanded: () -> Unit): Boolean {
        val origin = awayOrigin()?.takeUnless { reducedMotion }
        val specs = specs
        val lands = origin != null && specs != null && origin.end() != null
        if (origin != null && specs != null && lands) {
            run?.cancel()
            OverlayTrace.end(OverlayTrace.ENTER)
            OverlayTrace.begin(OverlayTrace.EXIT)
            origin.requestFocus()
            run =
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    flight.close(specs)
                    clear()
                    OverlayTrace.end(OverlayTrace.EXIT)
                    onLanded()
                }
        } else {
            drop()
        }
        return lands
    }

    /** Ends the flight where it is: the bubble draws its media again at once, and the scrim is gone. */
    fun drop() {
        if (flight.away == null) return
        clear()
        OverlayTrace.end(OverlayTrace.ENTER)
        val running = run
        run = null
        scope.launch {
            running?.cancelAndJoin()
            flight.reset()
        }
    }

    private fun awayOrigin(): MediaOriginNode? = flight.away?.let { flight.origins[it] }

    private fun clear() {
        flight.away = null
        flight.still = null
        flight.page = null
    }
}
