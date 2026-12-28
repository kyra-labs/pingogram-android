package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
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
import org.junit.jupiter.api.Assertions.assertSame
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

    @Test
    fun `an opening that ends with no page to take the still's place drops it`() {
        flight.still = STILL

        run { flight.open(::bubble, ::viewer, specs) }

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertNull(flight.still)
    }

    @Test
    fun `a profile picture's still stays until a page takes its place, however long that loads`() {
        flight.away = MediaFlightKey(chatId = 1, PAGE_MESSAGE, MediaFlightPlace.ProfileCarousel)
        flight.still = STILL

        run { flight.open(::bubble, ::viewer, specs) }

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertSame(STILL, flight.still)
    }

    @Test
    fun `an opening that ends with a page keeps the still for it to hand over`() {
        flight.still = STILL
        flight.page = MediaFlightPageNode(PAGE_MESSAGE)

        run { flight.open(::bubble, ::viewer, specs) }

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertSame(STILL, flight.still)
    }

    @Test
    fun `the still is dropped when a close ends the flight and not before`() {
        flight.still = STILL
        flight.page = MediaFlightPageNode(PAGE_MESSAGE)
        run {
            flight.open(::bubble, ::viewer, specs)
            assertSame(STILL, flight.still, "dropped by the opening reaching Open")
            tops.clear()
            val closing = launch { flight.close(specs) }
            while (tops.size < CANCEL_AT_FRAME) yield()
            assertSame(STILL, flight.still, "dropped while closing")
            closing.join()
        }

        assertNull(flight.still)
        assertIdle()
    }

    @Test
    fun `the still stays while a close interrupts an opening and goes when that close ends`() {
        flight.still = STILL
        var stillInClosing: ImageBitmap? = null
        var phaseInClosing: MediaFlightPhase? = null
        run {
            launch { flight.open(::bubble, ::viewer, specs) }
            launch {
                while (tops.size < INTERRUPT_AT_FRAME) yield()
                val closing = launch { flight.close(specs) }
                val closeFrom = tops.size
                while (tops.size < closeFrom + FIRST_FRAMES) yield()
                phaseInClosing = flight.phase
                stillInClosing = flight.still
                closing.join()
            }
        }

        assertEquals(MediaFlightPhase.Closing, phaseInClosing)
        assertSame(STILL, stillInClosing)
        assertNull(flight.still)
        assertIdle()
    }

    @Test
    fun `without a bubble the still stays while the scrim fades out and goes when it has`() {
        bubbleRect = null
        flight.still = STILL
        flight.page = MediaFlightPageNode(PAGE_MESSAGE)
        var stillMidFade: ImageBitmap? = null
        run {
            flight.open(::bubble, ::viewer, specs)
            launch { flight.close(specs) }
            while (flight.scrim > LATE) yield()
            stillMidFade = flight.still
        }

        assertSame(STILL, stillMidFade)
        assertNull(flight.still)
        assertIdle()
    }

    @Test
    fun `an opening cancelled with no other run drops the still`() {
        flight.still = STILL
        run {
            val opening = launch { flight.open(::bubble, ::viewer, specs) }
            while (tops.size < CANCEL_AT_FRAME) yield()
            assertSame(STILL, flight.still, "dropped while the opening ran")
            opening.cancel()
            opening.join()
        }

        assertNull(flight.still)
        assertIdle()
    }

    @Test
    fun `a closing cancelled with no other run drops the still`() {
        flight.still = STILL
        flight.page = MediaFlightPageNode(PAGE_MESSAGE)
        run {
            flight.open(::bubble, ::viewer, specs)
            tops.clear()
            val closing = launch { flight.close(specs) }
            while (tops.size < CANCEL_AT_FRAME) yield()
            assertSame(STILL, flight.still, "dropped while closing")
            closing.cancel()
            closing.join()
        }

        assertNull(flight.still)
        assertIdle()
    }

    @Test
    fun `an opening that another run takes over keeps the still for that run`() {
        flight.still = STILL
        flight.page = MediaFlightPageNode(PAGE_MESSAGE)
        run {
            val first = launch { flight.open(::bubble, ::viewer, specs) }
            while (tops.size < INTERRUPT_AT_FRAME) yield()
            val second = launch { flight.open(::bubble, ::viewer, specs) }
            yield()
            first.join()
            assertSame(STILL, flight.still, "dropped by the run that was taken over")
            second.join()
        }

        assertSame(STILL, flight.still)
        assertEquals(MediaFlightPhase.Open, flight.phase)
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
        const val PAGE_MESSAGE = 7L
        val STILL: ImageBitmap = FakeStill()
        val BUBBLE = MediaFlightEnd(Rect(0f, 0f, 400f, 300f))
        val VIEWER = MediaFlightEnd(Rect(100f, TRAVEL, 500f, TRAVEL + 300f))
    }
}

/** A picture that only has to be told apart from another and from null: the flight never reads its pixels. */
private class FakeStill : ImageBitmap {
    override val width = 1
    override val height = 1
    override val config = ImageBitmapConfig.Argb8888
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha = true

    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit

    override fun prepareToDraw() = Unit
}
