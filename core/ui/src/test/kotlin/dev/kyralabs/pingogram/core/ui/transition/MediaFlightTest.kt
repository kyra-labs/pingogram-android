package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * A flight opens from its bubble to rest at the viewer within ADR 0053's floor, closes back from wherever the finger
 * holds it onto the bubble as it is in each frame, lands once, ends Idle, and a close interrupting an opening carries
 * on from where it was. The scrim is the flight's alpha times what the hold leaves of it, and a close leaves with the
 * part of the finger's velocity that points at the bubble.
 */
class MediaFlightTest {
    private val flight = MediaFlight()
    private val specs =
        MediaFlightSpecs(
            spatial = ExpressiveMotionScheme.defaultSpatialSpec(),
            scrimIn = ExpressiveMotionScheme.defaultEffectsSpec(),
            scrimOut = ExpressiveMotionScheme.fastEffectsSpec(),
        )
    private val into = MediaFlightFrame()
    private var bubbleRect: Rect? = BUBBLE.picture
    private val tops = mutableListOf<Float>()
    private val scrims = mutableListOf<Float>()
    private val rides = mutableListOf<Float>()
    private val phases = mutableListOf<MediaFlightPhase>()
    private val landings = mutableListOf<Boolean>()
    private val covers = mutableListOf<Boolean>()
    private val arrivals = mutableListOf<Boolean>()
    private val uncovereds = mutableListOf<Boolean>()
    private var onFrame: () -> Unit = {}

    @Test
    fun `a new flight is idle with no scrim and nothing to follow`() {
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(0f, flight.scrim)
        assertFalse(flight.frame(into))
    }

    @Test
    fun `opening shows the bubble's frame first, moves in the next, never snaps and rests open at the viewer`() {
        run { flight.open(::bubble, ::viewer, specs) }

        assertTrue(MediaFlightPhase.Opening in phases)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(1f, flight.scrim)
        assertTrue(flight.frame(into))
        assertEquals(VIEWER.picture.top, into.picture.top, 1f)
        assertEquals(BUBBLE.picture.top, tops.first(), 0.01f)
        assertTrue(abs(tops[1] - BUBBLE.picture.top) > 1f, "no motion in the second frame: $tops")
        assertTrue(maxStep() < TRAVEL / 10, "snapped: $tops")
    }

    @Test
    fun `a flight of 1500 px rests within 600 ms of frames`() {
        run { flight.open(::bubble, ::viewer, specs) }

        assertTrue(tops.size * FRAME_MS <= MAX_REST_MS, "took ${tops.size} frames")
    }

    @Test
    fun `closing lands once the picture reaches the bubble then ends idle`() {
        run { flight.open(::bubble, ::viewer, specs) }
        tops.clear()
        landings.clear()
        run { flight.close(specs) }

        val reached = tops.indexOfFirst { it <= BUBBLE.picture.top }
        assertTrue(reached > 0, "never reached the bubble: $tops")
        assertEquals(List(tops.size) { it >= reached }, landings)
        assertTrue(MediaFlightPhase.Closing in phases)
        assertIdle()
    }

    @Test
    fun `a bubble that moves while closing is followed to where it ends`() {
        run { flight.open(::bubble, ::viewer, specs) }
        tops.clear()
        onFrame = { if (tops.size == MOVE_AT_FRAME) bubbleRect = BUBBLE.picture.translate(0f, -MOVE) }
        run { flight.close(specs) }

        assertEquals(BUBBLE.picture.top - MOVE, tops.last(), 1f)
        assertTrue(maxStep() < MOVE + TRAVEL / 10, "jumped: $tops")
        assertIdle()
    }

    @Test
    fun `a hold moves the viewer's end, a close leaves from it and lands, and the hold is dropped after`() {
        run { flight.open(::bubble, ::viewer, specs) }
        val hold = MediaFlightHold(Offset(0f, 120f), 0.9f)
        flight.hold = hold
        val held = VIEWER.held(hold).picture
        assertTrue(flight.frame(into))
        assertEquals(held.top, into.picture.top, 0.01f)
        assertEquals(held.height, into.picture.height, 0.01f)

        tops.clear()
        run { flight.close(specs) }

        assertTrue(abs(tops.first() - held.top) < abs(tops.first() - VIEWER.picture.top), "left from $tops")
        assertEquals(BUBBLE.picture.top, tops.last(), 1f)
        assertTrue(landings.last())
        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `without a bubble there is no flight, the flight is open at once and closing ends idle`() {
        bubbleRect = null
        run { flight.open(::bubble, ::viewer, specs) }

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(1f, flight.scrim)
        assertFalse(flight.frame(into))
        assertTrue(tops.isEmpty())

        run { flight.close(specs) }
        assertIdle()
    }

    @Test
    fun `closing a flight that is not open does nothing and runs no frame`() {
        run { flight.close(specs) }

        assertTrue(phases.isEmpty())
        assertIdle()
    }

    @Test
    fun `a close that interrupts the opening carries on from where it was and ends at the bubble`() {
        var openingEnded = false
        run {
            launch {
                flight.open(::bubble, ::viewer, specs)
                openingEnded = true
            }
            launch {
                while (tops.size < INTERRUPT_AT_FRAME) yield()
                tops.add(Float.NaN)
                flight.close(specs)
            }
        }

        val at = tops.indexOf(Float.NaN)
        tops.removeAt(at)
        assertFalse(openingEnded, "the opening went on to Open")
        assertTrue(abs(tops[at] - tops[at - 1]) < TRAVEL / 10, "jumped at the close: ${tops[at - 1]} to ${tops[at]}")
        assertTrue(maxStep() < TRAVEL / 10, "jumped: $tops")
        assertIdle()
    }

    @Test
    fun `a viewer with nothing away covers what is below and has arrived, in every frame of an opening`() {
        run { flight.open(::bubble, ::viewer, specs) }

        assertTrue(covers.isNotEmpty() && covers.all { it }, "not always covering: $covers")
        assertTrue(arrivals.all { it }, "not always arrived: $arrivals")
        assertTrue(flight.coversBelow)
        assertTrue(flight.arrived)
    }

    @Test
    fun `with a media away what is below shows from the first moment until the flight is open under a full scrim`() {
        flight.away = KEY
        assertFalse(flight.coversBelow, "covering before the first frame")
        assertFalse(flight.arrived, "arrived before the first frame")

        run { flight.open(::bubble, ::viewer, specs) }

        assertTrue(phases.size > 1)
        phases.indices.forEach { frame ->
            val open = phases[frame] == MediaFlightPhase.Open
            assertEquals(open && scrims[frame] >= 1f, covers[frame], "frame $frame of $phases, scrim ${scrims[frame]}")
            assertEquals(open, arrivals[frame], "frame $frame of $phases")
        }
        assertFalse(covers.first(), "covering in the first frame")
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(1f, flight.scrim)
        assertTrue(flight.coversBelow)
        assertTrue(flight.arrived)
    }

    @Test
    fun `a close of a media that is away uncovers what is below from its first frame`() {
        flight.away = KEY
        run { flight.open(::bubble, ::viewer, specs) }
        assertTrue(flight.coversBelow)
        covers.clear()
        arrivals.clear()

        run { flight.close(specs) }

        assertTrue(covers.isNotEmpty() && covers.none { it }, "covering during the close: $covers")
        assertTrue(arrivals.none { it }, "arrived during the close: $arrivals")
        assertFalse(flight.coversBelow)
    }

    @Test
    fun `an opening that is told to leave from the bubble snaps there from a way back in progress`() {
        run {
            flight.open(::bubble, ::viewer, specs)
            tops.clear()
            val closing = launch { flight.close(specs) }
            launch {
                while (tops.size < INTERRUPT_AT_FRAME) yield()
                tops.add(Float.NaN)
                // The driver cancels the run it replaces before it starts the next.
                closing.cancel()
                flight.open(::bubble, ::viewer, specs, fromBubble = true)
            }
        }

        val at = tops.indexOf(Float.NaN)
        tops.removeAt(at)
        assertTrue(abs(tops[at - 1] - BUBBLE.picture.top) > TRAVEL / 10, "not away from the bubble: $tops")
        assertEquals(BUBBLE.picture.top, tops[at], 0.01f)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(VIEWER.picture.top, tops.last(), 1f)
    }

    @Test
    fun `an opening that is not told to leave from the bubble goes on from where a way back is`() {
        run {
            flight.open(::bubble, ::viewer, specs)
            tops.clear()
            launch { flight.close(specs) }
            launch {
                while (tops.size < INTERRUPT_AT_FRAME) yield()
                tops.add(Float.NaN)
                flight.open(::bubble, ::viewer, specs)
            }
        }

        val at = tops.indexOf(Float.NaN)
        tops.removeAt(at)
        assertTrue(abs(tops[at] - tops[at - 1]) < TRAVEL / 10, "jumped: ${tops[at - 1]} to ${tops[at]}")
        assertEquals(MediaFlightPhase.Open, flight.phase)
    }

    @Test
    fun `an opening that is told to leave from the bubble snaps there from the viewer too`() {
        run { flight.open(::bubble, ::viewer, specs) }
        tops.clear()

        run { flight.open(::bubble, ::viewer, specs, fromBubble = true) }

        assertEquals(BUBBLE.picture.top, tops.first(), 0.01f)
        assertEquals(VIEWER.picture.top, tops.last(), 1f)
    }

    @Test
    fun `the screen below is not uncovered while idle, opening or open`() {
        assertFalse(flight.uncovered)

        run { flight.open(::bubble, ::viewer, specs) }

        assertTrue(uncovereds.isNotEmpty() && uncovereds.none { it }, "uncovered while opening: $uncovereds")
        assertFalse(flight.uncovered)
    }

    @Test
    fun `the screen below is uncovered only while closing and once the scrim has reached zero`() {
        run { flight.open(::bubble, ::viewer, specs) }
        phases.clear()
        scrims.clear()
        uncovereds.clear()

        run { flight.close(specs) }

        phases.indices.forEach { frame ->
            val expected = phases[frame] == MediaFlightPhase.Closing && scrims[frame] <= 0f
            assertEquals(expected, uncovereds[frame], "frame $frame: ${phases[frame]}, scrim ${scrims[frame]}")
        }
        val covered = phases.indices.count { phases[it] == MediaFlightPhase.Closing && scrims[it] > 0f }
        assertTrue(covered > 0, "the scrim was gone in the first frame: $scrims")
        val seen = phases.indices.count { uncovereds[it] }
        println("closing: ${phases.size} frames, $covered with a scrim, $seen uncovered while closing")
        assertTrue(seen > 0, "never uncovered while closing: ${phases.size} frames, scrims $scrims")
        assertFalse(flight.uncovered)
    }

    @Test
    fun `the scrim is the flight's alpha times the hold's`() {
        run { flight.open(::bubble, ::viewer, specs) }
        assertEquals(1f, flight.scrim)

        flight.hold = MediaFlightHold(Offset.Zero, 1f, scrim = 0.25f)
        assertEquals(0.25f, flight.scrim, 0.001f)
        flight.hold = MediaFlightHold(Offset(0f, 40f), 0.95f, scrim = 0.6f)
        assertEquals(0.6f, flight.scrim, 0.001f)
        flight.hold = MediaFlightHold.None
        assertEquals(1f, flight.scrim)
    }

    @Test
    fun `the controls fade is 1 with nothing away and the held scrim with something away`() {
        run { flight.open(::bubble, ::viewer, specs) }
        flight.hold = MediaFlightHold(Offset.Zero, 1f, scrim = 0.25f)

        assertEquals(1f, flight.fade)

        flight.away = KEY
        assertEquals(0.25f, flight.fade, 0.001f)
        flight.hold = MediaFlightHold.None
        assertEquals(1f, flight.fade, 0.001f)
    }

    @Test
    fun `a close from a throw towards the bubble is farther along in its first frames than one without`() {
        val plain = closeTops(MediaFlightHold.None)
        val thrown = closeTops(MediaFlightHold(Offset.Zero, 1f, velocity = Offset(0f, -THROW)))

        val ahead = (1..THROWN_FRAMES).all { thrown[it] < plain[it] - 1f }
        assertTrue(ahead, "thrown ${thrown.take(5)}, plain ${plain.take(5)}")
        assertEquals(BUBBLE.picture.top, thrown.last(), 1f)
    }

    @Test
    fun `a close from a throw away from the bubble is exactly a close without one`() {
        val plain = closeTops(MediaFlightHold.None)
        val thrown = closeTops(MediaFlightHold(Offset.Zero, 1f, velocity = Offset(0f, THROW)))

        assertEquals(plain, thrown)
    }

    @Test
    fun `a close adds the throw to the velocity it is given`() {
        val given = closeTops(MediaFlightHold.None, initialVelocity = -1f)
        val both = closeTops(MediaFlightHold(Offset.Zero, 1f, velocity = Offset(0f, -THROW)), initialVelocity = -1f)
        val thrown = closeTops(MediaFlightHold(Offset.Zero, 1f, velocity = Offset(0f, -THROW)))

        assertTrue(both[1] < given[1] - 1f, "both ${both.take(4)}, given ${given.take(4)}")
        assertTrue(both[1] < thrown[1] - 1f, "both ${both.take(4)}, thrown ${thrown.take(4)}")
    }

    @Test
    fun `a hard throw let go beside the bubble passes it by no more than a small bounce`() {
        // Held at twice the bubble's size with its centre 2 px under the bubble's: the way is 2 px, the throw
        // 3000 px/s.
        val widths = mutableListOf<Float>()
        onFrame = { if (flight.frame(into)) widths += into.picture.width }

        val tops = closeTops(MediaFlightHold(Offset(-100f, 2f - TRAVEL), 2f, velocity = Offset(0f, -THROW)))

        val narrowest = BUBBLE.picture.width * (1f - MAX_BOUNCE)
        assertTrue(widths.min() >= narrowest, "passed the bubble: the narrowest frame is ${widths.min()} px wide")
        assertEquals(BUBBLE.picture.top, tops.last(), 1f)
    }

    @Test
    fun `a throw is limited to the spring's natural frequency, and an ordinary one is far under it`() {
        val spring = mediaFlightSpec(specs.spatial, TRAVEL) as SpringSpec<Float>
        // 3000 px/s over a way of some 1500 px is about 2 a second.
        val ordinary = MediaFlightHold(Offset.Zero, 1f, velocity = Offset(0f, -THROW)).thrownTowards(BUBBLE, VIEWER)

        assertEquals(sqrt(spring.stiffness), maxThrow(spring), 0.001f)
        assertTrue(-ordinary < maxThrow(spring) / 2, "an ordinary throw of $ordinary is near the limit")
        assertEquals(Float.MAX_VALUE, maxThrow(tween(durationMillis = 200)))
    }

    @Test
    fun `a close from a thrown hold with nothing to interrupt lands once and ends idle`() {
        run { flight.open(::bubble, ::viewer, specs) }
        flight.hold = MediaFlightHold(Offset(0f, 120f), 0.9f, scrim = HELD_SCRIM, velocity = Offset(0f, -THROW))
        tops.clear()
        landings.clear()
        run { flight.close(specs) }

        val reached = tops.indexOfFirst { it <= BUBBLE.picture.top }
        assertTrue(reached > 0, "never reached the bubble: $tops")
        assertEquals(List(tops.size) { it >= reached }, landings)
        assertIdle()
    }

    @Test
    fun `what is below is covered again when the hold lets go of the scrim`() {
        flight.away = KEY
        run { flight.open(::bubble, ::viewer, specs) }
        assertTrue(flight.coversBelow)

        flight.hold = MediaFlightHold(Offset(0f, 40f), 0.95f, scrim = 0.6f)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertFalse(flight.coversBelow, "covering under a held scrim of ${flight.scrim}")

        flight.hold = MediaFlightHold.None
        assertEquals(1f, flight.scrim)
        assertTrue(flight.coversBelow)
    }

    @Test
    fun `a close from a held scrim starts at the held value, never rises and ends at nothing`() {
        run { flight.open(::bubble, ::viewer, specs) }
        flight.hold = MediaFlightHold(Offset(0f, 120f), 0.9f, scrim = HELD_SCRIM)
        scrims.clear()
        run { flight.close(specs) }

        assertEquals(HELD_SCRIM, scrims.first(), 0.01f)
        assertTrue(scrims.zipWithNext().all { (a, b) -> b <= a + 0.0001f }, "the scrim rose: $scrims")
        assertEquals(0f, scrims.last())
        assertEquals(0f, flight.scrim)
    }

    @Test
    fun `what a bubble draws over its media does not ride while the flight is idle, whatever is away`() {
        assertEquals(0f, flight.ride)
        flight.away = KEY
        assertEquals(0f, flight.ride)
    }

    @Test
    fun `it rides at the opposite of the flight's scrim while opening, from 1 in the first frame to 0 at rest`() {
        flight.away = KEY
        run { flight.open(::bubble, ::viewer, specs) }

        assertEquals(1f - scrims.first(), rides.first(), 0f)
        assertEquals(1f, rides.first(), RIDE_DELTA)
        assertEquals(scrims.map { 1f - it }, rides)
        assertEquals(0f, rides.last(), 0f)
        assertEquals(0f, flight.ride)
        assertTrue(rides.zipWithNext().all { (a, b) -> b <= a + 0.0001f }, "the ride rose: $rides")
    }

    @Test
    fun `it rides at nothing while no media is away`() {
        run { flight.open(::bubble, ::viewer, specs) }
        run { flight.close(specs) }

        assertTrue(rides.isNotEmpty())
        assertTrue(rides.all { it == 0f }, "rode with nothing away: $rides")
    }

    @Test
    fun `the finger's scrim does not change how it rides`() {
        flight.away = KEY
        run { flight.open(::bubble, ::viewer, specs) }
        flight.hold = MediaFlightHold(Offset(0f, 120f), 0.9f, scrim = HELD_SCRIM)
        assertEquals(HELD_SCRIM, flight.scrim, 0.001f)
        assertEquals(0f, flight.ride)

        scrims.clear()
        rides.clear()
        landings.clear()
        run { flight.close(specs) }

        // A closing from a held scrim of .5 starts with the flight's own scrim at 1: the ride at 0, not at .5.
        assertEquals(HELD_SCRIM, scrims.first(), 0.01f)
        assertEquals(0f, rides.first(), RIDE_DELTA)
        val beforeLanding = rides.filterIndexed { frame, _ -> !landings[frame] }
        assertTrue(beforeLanding.zipWithNext().all { (a, b) -> b >= a - 0.0001f }, "the ride fell: $rides")
    }

    @Test
    fun `it keeps riding at the opposite of the scrim once the closing media has landed`() {
        flight.away = KEY
        run { flight.open(::bubble, ::viewer, specs) }
        rides.clear()
        landings.clear()
        run { flight.close(specs) }

        assertTrue(landings.any { it } && landings.any { !it }, "never landed, or landed at once: $landings")
        val landed = rides.indices.filter { landings[it] }
        assertTrue(landed.all { rides[it] > HALF }, "faded out landed: $rides")
        assertTrue(rides.filterIndexed { frame, _ -> !landings[frame] }.max() > HALF, "never rode: $rides")
    }

    @Test
    fun `the away origin is null with nothing away and with no bubble that shows what is`() {
        assertNull(flight.awayOrigin)
        flight.away = KEY
        assertNull(flight.awayOrigin)
    }

    /** The picture's top in each frame of a close from [hold], after the flight has opened to rest. */
    private fun closeTops(
        hold: MediaFlightHold,
        initialVelocity: Float = 0f,
    ): List<Float> {
        run { flight.open(::bubble, ::viewer, specs) }
        flight.hold = hold
        tops.clear()
        run { flight.close(specs, initialVelocity) }
        return tops.toList()
    }

    private fun bubble() = bubbleRect?.let { MediaFlightEnd(it) }

    private fun viewer() = MediaFlightEnd(VIEWER.picture)

    private fun maxStep() = tops.zipWithNext { a, b -> abs(b - a) }.max()

    private fun assertIdle() {
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(0f, flight.scrim)
        assertFalse(flight.landed)
        assertFalse(flight.frame(into))
    }

    private fun run(block: suspend CoroutineScope.() -> Unit) =
        runTest {
            val clock =
                FramesAt120Hz {
                    phases += flight.phase
                    landings += flight.landed
                    scrims += flight.scrim
                    rides += flight.ride
                    covers += flight.coversBelow
                    arrivals += flight.arrived
                    uncovereds += flight.uncovered
                    if (flight.frame(into)) tops += into.picture.top
                    onFrame()
                }
            withContext(clock) {
                val display = launch { clock.run() }
                coroutineScope { block() }
                display.cancel()
            }
        }

    /**
     * A 120 Hz display's frames, one after another: every animation waiting for a frame gets the same one, and
     * [afterFrame] runs once each frame has.
     */
    private class FramesAt120Hz(
        private val afterFrame: () -> Unit,
    ) : MonotonicFrameClock {
        private val waiting = mutableListOf<(Long) -> Unit>()
        private var time = 0L

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine { continuation ->
                waiting += { if (continuation.isActive) continuation.resumeWith(runCatching { onFrame(it) }) }
            }

        suspend fun run() {
            while (true) {
                yield()
                if (waiting.isEmpty()) continue
                time += FRAME_NANOS
                val frame = waiting.toList()
                waiting.clear()
                frame.forEach { it(time) }
                afterFrame()
            }
        }
    }

    private companion object {
        const val FRAME_NANOS = 1_000_000_000L / 120
        const val FRAME_MS = 1000f / 120
        const val MAX_REST_MS = 600f
        const val TRAVEL = 1500f
        const val MOVE = 200f
        const val MOVE_AT_FRAME = 10
        const val INTERRUPT_AT_FRAME = 6
        const val THROW = 3000f
        const val THROWN_FRAMES = 3
        const val MAX_BOUNCE = 0.1f
        const val HELD_SCRIM = 0.5f
        const val RIDE_DELTA = 0.05f
        const val HALF = 0.5f
        val KEY = MediaFlightKey(1L, 7L)
        val BUBBLE = MediaFlightEnd(Rect(0f, 0f, 400f, 300f))
        val VIEWER = MediaFlightEnd(Rect(100f, TRAVEL, 500f, TRAVEL + 300f))
    }
}
