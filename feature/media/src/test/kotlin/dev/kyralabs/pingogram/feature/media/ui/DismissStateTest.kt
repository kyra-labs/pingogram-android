package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackShift
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * The viewer closes once ([DismissState.dismiss]): its exit plays while it is still on screen and can be swiped. Where
 * a flight carries the viewer's media, a drag, a swipe's spring back and a back gesture write the finger's hold to it,
 * each in the call that moves, until the viewer is on its way out; where none does, nothing is written.
 */
class DismissStateTest {
    private val scope = TestScope()
    private val flight = MediaFlight().apply { away = KEY }

    @Test
    fun `a swipe past the threshold closes the viewer`() {
        val state = DismissState()
        var closed = 0

        state.draggableState.dispatchRawDelta(HEIGHT * FAR)
        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = snap(), scope = scope) { closed++ }

        assertEquals(1, closed)
        assertTrue(state.isDismissed)
    }

    @Test
    fun `a second swipe while the viewer leaves closes nothing more`() {
        val state = DismissState()
        var closed = 0
        state.draggableState.dispatchRawDelta(HEIGHT * FAR)

        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = snap(), scope = scope) { closed++ }
        state.onDragStopped(velocity = HEIGHT * FAST, height = HEIGHT, spec = snap(), scope = scope) { closed++ }

        assertEquals(1, closed)
    }

    @Test
    fun `the back button after a swipe closes nothing more`() {
        val state = DismissState()
        var closed = 0
        state.draggableState.dispatchRawDelta(HEIGHT * FAR)
        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = snap(), scope = scope) { closed++ }

        state.dismiss { closed++ }

        assertEquals(1, closed)
    }

    @Test
    fun `a short swipe closes nothing`() {
        val state = DismissState()
        var closed = 0
        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)

        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = snap(), scope = scope) { closed++ }

        assertEquals(0, closed)
        assertEquals(false, state.isDismissed)
    }

    // The stories viewer closes on a swipe down only (docs/DESIGN_SYSTEM.md §5.1, Q-24).

    @Test
    fun `down only, a swipe up past the threshold closes nothing`() {
        val state = DismissState()
        var closed = 0
        state.draggableState.dispatchRawDelta(-HEIGHT * FAR)

        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = snap(), scope = scope, downOnly = true) { closed++ }

        assertEquals(0, closed)
        assertEquals(false, state.isDismissed)
    }

    @Test
    fun `down only, a swipe down past the threshold still closes`() {
        val state = DismissState()
        var closed = 0
        state.draggableState.dispatchRawDelta(HEIGHT * FAR)

        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = snap(), scope = scope, downOnly = true) { closed++ }

        assertEquals(1, closed)
    }

    private fun flownState() =
        DismissState().apply {
            flight =
                DismissFlight(this@DismissStateTest.flight, HEIGHT, SHIFT)
        }

    private fun assertOffset(
        x: Float,
        y: Float,
        hold: MediaFlightHold = flight.hold,
    ) {
        assertEquals(x, hold.offset.x, DELTA, "x of ${hold.offset}")
        assertEquals(y, hold.offset.y, DELTA, "y of ${hold.offset}")
    }

    @Test
    fun `a drag delta writes the offset and the scrim to the flight in the same call`() {
        val state = flownState()

        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)

        assertOffset(0f, HEIGHT * SHORT)
        assertEquals(1f - state.fraction(HEIGHT), flight.hold.scrim, DELTA)
        assertEquals(1f - SHORT / DRAG_FADE, flight.hold.scrim, DELTA)
        assertEquals(1f, flight.hold.scale)
        assertEquals(Offset.Zero, flight.hold.velocity)
        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        assertOffset(0f, 2 * HEIGHT * SHORT)
        assertEquals(1f - 2 * SHORT / DRAG_FADE, flight.hold.scrim, DELTA)
    }

    @Test
    fun `a back gesture from the left edge writes its scale and a shift aside to the right`() {
        val state = flownState()

        state.followBack(0.5f, fromRight = false)

        val scale = predictiveBackScale(0.5f)
        assertEquals(scale, flight.hold.scale)
        assertTrue(scale < 1f)
        assertOffset(predictiveBackShift(scale, SHIFT), 0f)
        assertTrue(flight.hold.offset.x > 0f)
        assertEquals(1f - state.fraction(HEIGHT), flight.hold.scrim, DELTA)
        assertEquals(0.5f, flight.hold.scrim, DELTA)
    }

    @Test
    fun `a back gesture from the right edge writes the same shift to the left`() {
        val state = flownState()

        state.followBack(0.5f, fromRight = true)

        val scale = predictiveBackScale(0.5f)
        assertEquals(scale, flight.hold.scale)
        assertOffset(-predictiveBackShift(scale, SHIFT), 0f)
        assertTrue(flight.hold.offset.x < 0f)
    }

    @Test
    fun `the shift grows with the gesture and is the whole range at its end`() {
        val state = flownState()

        state.followBack(0f, fromRight = false)
        assertOffset(0f, 0f)
        assertEquals(MediaFlightHold.None.scale, flight.hold.scale)
        state.followBack(1f, fromRight = false)
        assertOffset(SHIFT, 0f)
        assertEquals(0f, flight.hold.scrim, DELTA)
    }

    @Test
    fun `a gesture's return keeps the edge it came from`() {
        val state = flownState()
        state.followBack(0.8f, fromRight = true)

        state.followBack(0.4f)

        val scale = predictiveBackScale(0.4f)
        assertEquals(scale, flight.hold.scale)
        assertOffset(-predictiveBackShift(scale, SHIFT), 0f)

        state.followBack(0.3f, fromRight = false)
        state.followBack(0.2f)
        assertOffset(predictiveBackShift(predictiveBackScale(0.2f), SHIFT), 0f)
    }

    @Test
    fun `a back gesture and a drag write both to the one hold`() {
        val state = flownState()
        state.followBack(0.5f, fromRight = false)

        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)

        assertOffset(predictiveBackShift(predictiveBackScale(0.5f), SHIFT), HEIGHT * SHORT)
        assertEquals(predictiveBackScale(0.5f), flight.hold.scale)
        // The scrim follows whichever is farther: the gesture's 0.5 here, not the drag's 0.1.
        assertEquals(0.5f, flight.hold.scrim, DELTA)
    }

    @Test
    fun `a swipe that closes the viewer writes its release velocity and the dragged offset once`() {
        val state = flownState()
        state.draggableState.dispatchRawDelta(HEIGHT * FAR)
        assertEquals(Offset.Zero, flight.hold.velocity)
        var closed = 0

        state.onDragStopped(velocity = RELEASE, height = HEIGHT, spec = snap(), scope = scope) { closed++ }

        assertEquals(1, closed)
        assertEquals(Offset(0f, RELEASE), flight.hold.velocity)
        assertOffset(0f, HEIGHT * FAR)
    }

    @Test
    fun `nothing is written after the viewer is on its way out`() {
        val state = flownState()
        state.draggableState.dispatchRawDelta(HEIGHT * FAR)
        state.onDragStopped(velocity = RELEASE, height = HEIGHT, spec = snap(), scope = scope) {}
        val written = flight.hold

        state.followBack(0.9f, fromRight = true)
        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        state.onDragStopped(velocity = -RELEASE, height = HEIGHT, spec = snap(), scope = scope) {}

        assertSame(written, flight.hold)
    }

    @Test
    fun `the back button's close leaves the hold as it was`() {
        val state = flownState()
        state.followBack(0.5f, fromRight = false)
        val written = flight.hold

        state.dismiss {}
        state.followBack(0.7f)

        assertSame(written, flight.hold)
    }

    @Test
    fun `completing a back gesture leaves the layout's scale alone where a flight carries the media`() {
        val state = flownState()
        state.followBack(0.5f, fromRight = false)

        state.leaveAtBackScale()

        assertEquals(1f, state.leftAtScale)
    }

    @Test
    fun `completing a back gesture lays the content out at its scale where no flight carries it`() {
        val state = DismissState()
        state.followBack(0.5f)

        state.leaveAtBackScale()

        assertEquals(predictiveBackScale(0.5f), state.leftAtScale)
    }

    @Test
    fun `a viewer is flown while its flight has a media away`() {
        val state = flownState()
        assertTrue(state.flown)

        flight.away = null
        assertFalse(state.flown)
        flight.away = KEY
        assertTrue(state.flown)
        state.flight = null
        assertFalse(state.flown)
    }

    @Test
    fun `with no flight nothing is written, and a gesture still moves the content`() {
        val state = DismissState()

        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        state.followBack(0.5f, fromRight = true)

        assertFalse(state.flown)
        assertEquals(HEIGHT * SHORT, state.dragOffset)
        assertEquals(0.5f, state.backProgress)
        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `with a flight that has nothing away nothing is written`() {
        val idle = MediaFlight()
        val state = DismissState().apply { flight = DismissFlight(idle, HEIGHT, SHIFT) }

        state.draggableState.dispatchRawDelta(HEIGHT * FAR)
        state.followBack(0.5f, fromRight = true)
        state.onDragStopped(velocity = RELEASE, height = HEIGHT, spec = snap(), scope = scope) {}

        assertFalse(state.flown)
        assertSame(MediaFlightHold.None, idle.hold)
        state.leaveAtBackScale()
        assertEquals(predictiveBackScale(0.5f), state.leftAtScale)
    }

    @Test
    fun `a drag that springs back writes a hold in each frame and ends where the viewer lays the media out`() {
        val state = flownState()
        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        val frames = mutableListOf<MediaFlightHold>()
        val clock = FramesRecording { frames += flight.hold }
        val springing = CoroutineScope(Dispatchers.Unconfined + clock)

        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = spring(), scope = springing) { error("closed") }

        assertTrue(frames.size > 2, "frames: ${frames.size}")
        assertTrue(frames.dropLast(1).all { it.offset.y != 0f }, "settled before its last frame: $frames")
        frames.forEach { assertEquals(1f - abs(it.offset.y) / (HEIGHT * DRAG_FADE), it.scrim, DELTA, "scrim of $it") }
        assertEquals(MediaFlightHold(Offset.Zero, 1f, 1f, Offset.Zero), flight.hold)
        assertEquals(MediaFlightHold.None, flight.hold)
        assertEquals(0f, state.dragOffset)
    }

    @Test
    fun `a spring back writes the offset it has just moved the content to`() {
        val state = flownState()
        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        val written = mutableListOf<Pair<Float, Float>>()
        val clock = FramesRecording { written += state.dragOffset to flight.hold.offset.y }

        state.onDragStopped(
            velocity = 0f,
            height = HEIGHT,
            spec = spring(),
            scope = CoroutineScope(Dispatchers.Unconfined + clock),
        ) {}

        assertTrue(written.isNotEmpty())
        assertTrue(written.all { (dragged, held) -> dragged == held }, "$written")
    }

    /** A display whose every frame comes at once, 16 ms after the last, and runs [afterFrame] once it has drawn. */
    private class FramesRecording(
        private val afterFrame: () -> Unit,
    ) : MonotonicFrameClock {
        private var time = 0L

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            time += FRAME_NANOS
            return onFrame(time).also { afterFrame() }
        }
    }

    private companion object {
        const val MESSAGE = 7L
        val KEY = MediaFlightKey(0L, MESSAGE)
        const val SHIFT = 40f
        const val DELTA = 0.001f
        const val DRAG_FADE = 0.5f
        const val RELEASE = 800f
        const val FRAME_NANOS = 16_000_000L
        const val HEIGHT = 2_000f
        const val FAR = 0.5f
        const val SHORT = 0.05f
        const val FAST = 3f
    }
}
