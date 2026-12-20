package dev.kyralabs.pingogram.core.ui.transition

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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * A run of a [MediaFlight] that another run interrupts leaves the flight to that other run, and a run that is
 * cancelled with no other after it leaves the flight idle at rest.
 */
class MediaFlightInterruptTest {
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
    private val phases = mutableListOf<MediaFlightPhase>()
    private val scrims = mutableListOf<Float>()

    @Test
    fun `without a bubble a close within the scrim's fade-in is not undone by the opening`() {
        bubbleRect = null
        var openReturned = false
        var scrimAtClose = -1f
        var closeFrom = -1
        run {
            launch {
                flight.open(::bubble, ::viewer, specs)
                openReturned = true
            }
            launch {
                while (flight.scrim < EARLY) yield()
                scrimAtClose = flight.scrim
                closeFrom = phases.size
                flight.close(specs)
            }
        }

        assertTrue(scrimAtClose > 0f && scrimAtClose < 1f, "not mid fade-in: $scrimAtClose")
        assertTrue(openReturned, "the opening never returned")
        assertFalse(MediaFlightPhase.Open in phases.drop(closeFrom), "open after the close began: $phases")
        assertIdle()
    }

    @Test
    fun `without a bubble an opening during the close's fade-out ends open with the scrim never falling again`() {
        bubbleRect = null
        var scrimAtReopen = -1f
        var reopenFrom = -1
        run {
            flight.open(::bubble, ::viewer, specs)
            launch { flight.close(specs) }
            while (flight.scrim > LATE) yield()
            scrimAtReopen = flight.scrim
            reopenFrom = scrims.size
            flight.open(::bubble, ::viewer, specs)
        }

        assertTrue(scrimAtReopen > 0f && scrimAtReopen < 1f, "not mid fade-out: $scrimAtReopen")
        assertFalse(MediaFlightPhase.Idle in phases.drop(reopenFrom), "idle during the reopening: $phases")
        // The fade-out's speed carries on for a frame or two, then the scrim only rises: one turn, no snap to 0.
        val after = scrims.drop(reopenFrom)
        val turn = after.indexOf(after.min())
        assertTrue(after[turn] > 0f, "snapped to 0: $after")
        assertTrue(after.drop(turn).zipWithNext().all { (a, b) -> b >= a - EPSILON }, "fell again: $after")
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(1f, flight.scrim)
    }

    @Test
    fun `an opening during a close that only fades the scrim leaves from the bubble and ends open`() {
        run {
            flight.open(::bubble, ::viewer, specs)
            bubbleRect = null
            launch { flight.close(specs) }
            while (flight.scrim > LATE) yield()
            assertTrue(flight.scrim > 0f, "the fade-out was over")
            bubbleRect = BUBBLE.picture
            tops.clear()
            flight.open(::bubble, ::viewer, specs)
        }

        assertEquals(BUBBLE.picture.top, tops.first(), 0.01f)
        assertTrue(tops.take(FIRST_FRAMES).zipWithNext().all { (a, b) -> b >= a - EPSILON }, "turned back: $tops")
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(1f, flight.scrim)
        assertEquals(VIEWER.picture.top, tops.last(), 1f)
    }

    @Test
    fun `an opening cancelled mid-flight leaves the flight idle at rest`() {
        run {
            val opening = launch { flight.open(::bubble, ::viewer, specs) }
            while (tops.size < CANCEL_AT_FRAME) yield()
            flight.hold = MediaFlightHold(Offset(0f, 120f), 0.9f)
            opening.cancel()
            opening.join()
        }

        assertIdle()
        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `a closing cancelled mid-flight leaves the flight idle at rest`() {
        run {
            flight.open(::bubble, ::viewer, specs)
            flight.hold = MediaFlightHold(Offset(0f, 120f), 0.9f)
            tops.clear()
            val closing = launch { flight.close(specs) }
            while (tops.size < CANCEL_AT_FRAME) yield()
            closing.cancel()
            closing.join()
        }

        assertIdle()
        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `a close that interrupts the opening keeps its speed, turns round without a jump and ends at the bubble`() {
        var closeFrom = -1
        run {
            launch { flight.open(::bubble, ::viewer, specs) }
            launch {
                while (tops.size < INTERRUPT_AT_FRAME) yield()
                closeFrom = tops.size
                flight.close(specs)
            }
        }

        val before = tops[closeFrom - 1]
        assertTrue(tops.drop(closeFrom).max() > before + 1f, "turned at once, the speed was dropped: $tops")
        assertTrue(maxStep() < TRAVEL / 10, "jumped: $tops")
        assertEquals(BUBBLE.picture.top, tops.last(), 1f)
        assertIdle()
    }

    @Test
    fun `an opening after a completed close starts at the bubble again`() {
        run {
            flight.open(::bubble, ::viewer, specs)
            flight.close(specs)
            assertIdle()
            tops.clear()
            flight.open(::bubble, ::viewer, specs)
        }

        assertEquals(BUBBLE.picture.top, tops.first(), 0.01f)
        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(VIEWER.picture.top, tops.last(), 1f)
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
                    scrims += flight.scrim
                    if (flight.frame(into)) tops += into.picture.top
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
        const val TRAVEL = 1500f
        const val EARLY = 0.2f
        const val LATE = 0.7f
        const val EPSILON = 1e-4f
        const val CANCEL_AT_FRAME = 8
        const val INTERRUPT_AT_FRAME = 6
        const val FIRST_FRAMES = 10
        val BUBBLE = MediaFlightEnd(Rect(0f, 0f, 400f, 300f))
        val VIEWER = MediaFlightEnd(Rect(100f, TRAVEL, 500f, TRAVEL + 300f))
    }
}
