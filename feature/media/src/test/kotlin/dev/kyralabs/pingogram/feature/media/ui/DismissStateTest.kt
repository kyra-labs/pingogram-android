package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackShift
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.feature.media.ui.zoom.Zoom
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
    fun `the finger feels the line where letting go closes the viewer, both ways, and not the spring back`() {
        val haptics = RecordingHaptics()
        val state = DismissState(haptics)
        state.onDragStarted(HEIGHT)
        state.draggableState.dispatchRawDelta(HEIGHT * 0.14f)
        assertEquals(emptyList<Any>(), haptics.played)

        // Past it, further, and back.
        listOf(0.02f, 0.3f, -0.4f).forEach { state.draggableState.dispatchRawDelta(HEIGHT * it) }
        assertEquals(List(2) { AppHapticEffect.Threshold }, haptics.played)

        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = snap(), scope = scope) {}
        assertEquals(2, haptics.played.size)
        // The other way closes it too.
        state.draggableState.dispatchRawDelta(-HEIGHT * 0.3f)
        assertEquals(3, haptics.played.size)
    }

    @Test
    fun `where only a swipe down closes, one up is not felt`() {
        val haptics = RecordingHaptics()
        val state = DismissState(haptics)
        state.onDragStarted(HEIGHT, downOnly = true)

        state.draggableState.dispatchRawDelta(-HEIGHT * 0.3f)
        assertEquals(emptyList<Any>(), haptics.played)

        state.draggableState.dispatchRawDelta(HEIGHT * 0.5f)
        assertEquals(listOf(AppHapticEffect.Threshold), haptics.played)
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

    /** A state whose flight reads the photo's zoom from [zoom] at the time of each write. */
    private fun zoomedState(zoom: () -> Zoom = { ZOOM }) =
        DismissState().apply { flight = DismissFlight(this@DismissStateTest.flight, HEIGHT, SHIFT, zoom) }

    @Test
    fun `a zoomed photo at rest has nothing of its zoom in the hold`() {
        val state = zoomedState()

        state.followBack(0f)
        assertEquals(MediaFlightHold.None, flight.hold)

        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        state.draggableState.dispatchRawDelta(-HEIGHT * SHORT)
        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `a back gesture holds the zoomed photo at the zoom's scale and pan under the gesture's scale and shift`() {
        val state = zoomedState()

        state.followBack(0.5f, fromRight = false)

        val scale = predictiveBackScale(0.5f)
        assertEquals(ZOOM.scale * scale, flight.hold.scale, DELTA)
        assertOffset(ZOOM.pan.x * scale + predictiveBackShift(scale, SHIFT), ZOOM.pan.y * scale)
        state.followBack(0.5f, fromRight = true)
        assertOffset(ZOOM.pan.x * scale - predictiveBackShift(scale, SHIFT), ZOOM.pan.y * scale)
    }

    @Test
    fun `a drag holds the zoomed photo at the zoom's scale and pan moved by the drag`() {
        val state = zoomedState()

        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)

        assertEquals(ZOOM.scale, flight.hold.scale, DELTA)
        assertOffset(ZOOM.pan.x, ZOOM.pan.y + HEIGHT * SHORT)
    }

    @Test
    fun `a back gesture that returns to nothing leaves no hold, so the zoom's own layer draws again`() {
        val state = zoomedState()
        state.followBack(0.7f, fromRight = false)
        state.followBack(0.3f)

        state.followBack(0f)

        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `a back gesture from the right edge that returns to nothing leaves no hold either`() {
        val state = zoomedState()
        state.followBack(0.7f, fromRight = true)

        state.followBack(0f)

        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `a drag that springs back to nothing leaves no hold with a zoomed photo`() {
        val state = zoomedState()
        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        val springing = CoroutineScope(Dispatchers.Unconfined + FramesRecording {})

        state.onDragStopped(velocity = 0f, height = HEIGHT, spec = spring(), scope = springing) { error("closed") }

        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `leaving with no gesture writes the zoom as the hold, once`() {
        val state = zoomedState()
        var closed = 0

        state.dismiss { closed++ }

        val written = flight.hold
        assertEquals(1, closed)
        assertEquals(ZOOM.scale, written.scale, 0f)
        assertEquals(ZOOM.pan, written.offset)
        assertEquals(1f, written.scrim, 0f)
        assertEquals(Offset.Zero, written.velocity)
        state.followBack(0.5f, fromRight = true)
        state.draggableState.dispatchRawDelta(HEIGHT * SHORT)
        state.dismiss { closed++ }
        assertSame(written, flight.hold)
        assertEquals(1, closed)
    }

    @Test
    fun `leaving after a back gesture keeps the gesture's scale times the zoom's`() {
        val state = zoomedState()
        state.followBack(0.5f, fromRight = false)

        state.dismiss {}

        val scale = predictiveBackScale(0.5f)
        assertEquals(ZOOM.scale * scale, flight.hold.scale, DELTA)
        assertOffset(ZOOM.pan.x * scale + predictiveBackShift(scale, SHIFT), ZOOM.pan.y * scale)
    }

    @Test
    fun `a swipe that closes a zoomed photo leaves with the zoom, the dragged offset and its release velocity`() {
        val state = zoomedState()
        state.draggableState.dispatchRawDelta(HEIGHT * FAR)

        state.onDragStopped(velocity = RELEASE, height = HEIGHT, spec = snap(), scope = scope) {}

        assertEquals(ZOOM.scale, flight.hold.scale, DELTA)
        assertOffset(ZOOM.pan.x, ZOOM.pan.y + HEIGHT * FAR)
        assertEquals(Offset(0f, RELEASE), flight.hold.velocity)
    }

    @Test
    fun `leaving with a photo that is fitted writes no hold that moves`() {
        val state = DismissState().apply { flight = DismissFlight(this@DismissStateTest.flight, HEIGHT, SHIFT) }

        state.dismiss {}

        assertEquals(MediaFlightHold.None, flight.hold)
    }

    @Test
    fun `the zoom is read when the hold is written`() {
        var zoom = ZOOM
        val state = zoomedState { zoom }
        state.followBack(0.5f, fromRight = false)
        val scale = predictiveBackScale(0.5f)
        assertEquals(ZOOM.scale * scale, flight.hold.scale, DELTA)

        zoom = Zoom(4f, Offset(-10f, 20f))
        state.followBack(0.5f)

        assertEquals(4f * scale, flight.hold.scale, DELTA)
        assertOffset(-10f * scale + predictiveBackShift(scale, SHIFT), 20f * scale)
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
        val ZOOM = Zoom(2.5f, Offset(40f, -30f))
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
