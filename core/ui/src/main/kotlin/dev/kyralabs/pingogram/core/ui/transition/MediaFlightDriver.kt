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

    // What to tell when the media that is flying back has landed; null while none is.
    private var landing: (() -> Unit)? = null

    // Where the bubble of the media that is away last was, for a flight whose bubble leaves the layout mid-way.
    private var lastBubble: MediaFlightEnd? = null
    private var lastBubbleOf: MediaFlightKey? = null

    /**
     * Sends [key]'s media off to the viewer, in the caller's frame: the still is the bubble's picture
     * where the bubble shows it, and the spring has started when this returns. False, and nothing changed, without a
     * bubble that shows it or with reduced motion: the viewer then comes in as any overlay.
     */
    fun depart(key: MediaFlightKey): Boolean {
        val origin = flight.origins[key]?.takeUnless { reducedMotion }
        val specs = specs?.at(key.place)
        val leaves = origin != null && specs != null && origin.end() != null
        if (origin != null && specs != null && leaves) {
            // The same media sent off again on its way back turns round where it is; any other leaves its bubble.
            val turnsRound = landing != null && flight.away == key
            run?.cancel()
            // A media still on its way back has landed as far as its viewer is concerned: that viewer goes now.
            finishLanding()
            flight.page = null
            flight.still = origin.picture()
            flight.away = key
            OverlayTrace.begin(OverlayTrace.ENTER)
            // Undispatched: the flight is on its way before the frame of the tap is drawn.
            run =
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    // Both ends follow the message that is away: the viewer may page to another before it closes.
                    flight.open(
                        bubble = { bubbleEnd() },
                        viewer = { flight.page?.end() ?: bubbleEnd()?.fittedIn(bounds) },
                        specs = specs,
                        fromBubble = !turnsRound,
                    )
                    OverlayTrace.end(OverlayTrace.ENTER)
                }
        }
        return leaves
    }

    /**
     * Sends the media that is away back to the bubble of its message, from where it is, and calls [onLanded] in the
     * frame the flight ends, or as another media departs before that: the bubble draws its own media again from the
     * landing. Focus goes to that bubble now. False, and the flight just ends ([drop]), without a bubble that
     * shows that message or with reduced motion: the viewer then goes out as any overlay.
     */
    fun land(onLanded: () -> Unit): Boolean {
        val origin = awayOrigin()?.takeUnless { reducedMotion }
        val specs = origin?.let { specs?.at(it.key.place) }
        val lands = origin != null && specs != null && origin.end() != null
        if (origin != null && specs != null && lands) {
            run?.cancel()
            OverlayTrace.end(OverlayTrace.ENTER)
            OverlayTrace.begin(OverlayTrace.EXIT)
            origin.landingFocus.request()
            landing = onLanded
            run =
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    flight.close(specs)
                    finishLanding()
                }
        } else {
            drop()
        }
        return lands
    }

    /** Ends the flight where it is: the bubble draws its media again at once, and the scrim is gone. */
    fun drop() {
        if (flight.away == null) return
        if (landing != null) OverlayTrace.end(OverlayTrace.EXIT)
        landing = null
        clear()
        OverlayTrace.end(OverlayTrace.ENTER)
        val running = run
        run = null
        scope.launch {
            running?.cancelAndJoin()
            flight.rest()
        }
    }

    private fun awayOrigin(): MediaOriginNode? = flight.away?.let { flight.origins[it] }

    /**
     * The end at the bubble of the media that is away; once that bubble has left the layout mid-flight (scrolled
     * off, its item recycled), where it last was: the media keeps its way and never jumps to where it rests.
     */
    private fun bubbleEnd(): MediaFlightEnd? {
        val away = flight.away
        val end = away?.let { flight.origins[it] }?.end()
        if (end != null) {
            lastBubble = end
            lastBubbleOf = away
        }
        return end ?: lastBubble?.takeIf { lastBubbleOf == away }
    }

    /** The media that was flying back is home: its viewer is told, once, by the landing or by what cut it short. */
    private fun finishLanding() {
        val landed = landing ?: return
        landing = null
        clear()
        OverlayTrace.end(OverlayTrace.EXIT)
        landed()
    }

    private fun clear() {
        flight.away = null
        flight.still = null
        flight.page = null
        lastBubble = null
        lastBubbleOf = null
    }
}
