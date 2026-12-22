package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import dev.kyralabs.pingogram.core.ui.theme.MOTION_REST_THRESHOLD_PX
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.min

/**
 * A flight's frame is the lerp of its two ends' rectangles, overshooting linearly past them while its corners stop at
 * the ends'; a held end scales about its picture's centre; the flight's spring rests within the pixel threshold; a
 * hold moves the photo when it has an offset or a scale, and throws a flight back only towards the bubble.
 */
class MediaFlightFrameTest {
    private val frame = MediaFlightFrame()

    @Test
    fun `the frame is the bubble at 0 and the viewer at 1`() {
        frame.set(BUBBLE, VIEWER, 0f)
        assertFrame(BUBBLE.picture, BUBBLE.visible, BUBBLE.corners)
        frame.set(BUBBLE, VIEWER, 1f)
        assertFrame(VIEWER.picture, VIEWER.visible, VIEWER.corners)
    }

    @Test
    fun `halfway every edge and every corner is halfway so the crop opens as it grows`() {
        frame.set(BUBBLE, VIEWER, 0.5f)
        assertFrame(Rect(50f, 100f, 450f, 500f), Rect(60f, 120f, 440f, 480f), MediaFlightCorners(14f, 12f, 4f, 2f))
    }

    @Test
    fun `past the ends the rectangles overshoot while the corners stay at that end's`() {
        frame.set(BUBBLE, VIEWER, 1.1f)
        assertFrame(Rect(110f, 220f, 510f, 740f), Rect(108f, 216f, 512f, 744f), VIEWER.corners)
        frame.set(BUBBLE, VIEWER, -0.1f)
        assertFrame(Rect(-10f, -20f, 390f, 260f), Rect(12f, 24f, 368f, 216f), BUBBLE.corners)
    }

    @Test
    fun `a bubble that moved between frames moves the frame with it`() {
        frame.set(BUBBLE, VIEWER, 0.5f)
        val scrolled =
            BUBBLE.copy(picture = BUBBLE.picture.translate(0f, -50f), visible = BUBBLE.visible.translate(0f, -50f))
        frame.set(scrolled, VIEWER, 0.5f)
        assertFrame(Rect(50f, 75f, 450f, 475f), Rect(60f, 95f, 440f, 455f), MediaFlightCorners(14f, 12f, 4f, 2f))
    }

    @Test
    fun `the frame takes the bubble end's dim and not the viewer end's at any progress`() {
        val dimmed = BUBBLE.copy(dim = 0.1f)
        val viewer = VIEWER.copy(dim = 0.5f)

        listOf(0f, 0.5f, 1f, 1.1f).forEach { progress ->
            frame.set(dimmed, viewer, progress)
            assertEquals(0.1f, frame.dim)
        }

        frame.set(BUBBLE, viewer, 0.5f)
        assertEquals(0f, frame.dim)
    }

    @Test
    fun `the origin is the bubble's visible rectangle at any progress`() {
        listOf(-0.1f, 0f, 0.25f, 0.5f, 1f, 1.1f).forEach { progress ->
            frame.set(BUBBLE, VIEWER, progress)
            assertRect(BUBBLE.visible, frame.origin.rect())
        }
    }

    @Test
    fun `the origin follows a bubble that moved and ignores a hold on the viewer's end`() {
        val scrolled =
            BUBBLE.copy(picture = BUBBLE.picture.translate(0f, -50f), visible = BUBBLE.visible.translate(0f, -50f))

        frame.set(scrolled, VIEWER.held(MediaFlightHold(Offset(30f, 40f), 0.8f)), 0.5f)

        assertRect(Rect(20f, -10f, 380f, 210f), frame.origin.rect())
    }

    @Test
    fun `holding nothing returns the same end`() {
        assertSame(BUBBLE, BUBBLE.held(MediaFlightHold.None))
    }

    @Test
    fun `a hold scales both rectangles about the picture's centre then moves them`() {
        val held = BUBBLE.held(MediaFlightHold(Offset(10f, 20f), 0.9f))
        assertRect(Rect(30f, 35f, 390f, 305f), held.picture)
        assertRect(Rect(48f, 71f, 372f, 269f), held.visible)
        assertEquals(BUBBLE.corners, held.corners)
    }

    @Test
    fun `a hold with a zoom's scale and pan is the zoomed rectangle`() {
        listOf(
            Rect(0f, 0f, 400f, 300f) to Zoom(2.5f, Offset(40f, -30f)),
            Rect(100f, 200f, 500f, 700f) to Zoom(1.5f, Offset(-25f, 10f)),
            Rect(-20f, 50f, 180f, 130f) to Zoom(5f, Offset(0f, 75f)),
        ).forEach { (box, zoom) ->
            val held = MediaFlightEnd(box).held(MediaFlightHold(zoom.pan, zoom.scale))

            assertRect(zoomLayerRect(box, zoom), held.picture)
        }
    }

    @Test
    fun `a hold with a zoom and a back gesture's scale and shift is the zoom, then the back scale, then the shift`() {
        val box = Rect(0f, 0f, 400f, 300f)
        val zoom = Zoom(2.5f, Offset(40f, -30f))
        val back = 0.93f
        val shift = Offset(12f, 80f)

        val held = MediaFlightEnd(box).held(MediaFlightHold(zoom.pan * back + shift, zoom.scale * back))

        val zoomed = zoomLayerRect(box, zoom)
        val centre = box.center
        val expected =
            Rect(
                centre.x + (zoomed.left - centre.x) * back + shift.x,
                centre.y + (zoomed.top - centre.y) * back + shift.y,
                centre.x + (zoomed.right - centre.x) * back + shift.x,
                centre.y + (zoomed.bottom - centre.y) * back + shift.y,
            )
        assertRect(expected, held.picture)
    }

    /** What a layer scaled about [box]'s centre by the zoom's scale then moved by its pan draws. */
    private fun zoomLayerRect(
        box: Rect,
        zoom: Zoom,
    ): Rect {
        val centre = box.center

        fun x(edge: Float) = centre.x + (edge - centre.x) * zoom.scale + zoom.pan.x

        fun y(edge: Float) = centre.y + (edge - centre.y) * zoom.scale + zoom.pan.y
        return Rect(x(box.left), y(box.top), x(box.right), y(box.bottom))
    }

    @Test
    fun `the travel is the largest edge move across the picture and the visible part`() {
        assertEquals(440f, mediaFlightTravel(BUBBLE, VIEWER))
        val inset = MediaFlightEnd(Rect(0f, 0f, 100f, 100f), Rect(10f, 10f, 90f, 90f))
        assertEquals(10f, mediaFlightTravel(inset, MediaFlightEnd(inset.picture)))
    }

    @Test
    fun `a long flight's spring keeps the scheme's feel and rests within a pixel threshold`() {
        val scheme = ExpressiveMotionScheme.defaultSpatialSpec<Float>() as SpringSpec<Float>
        val spec = assertInstanceOf(SpringSpec::class.java, mediaFlightSpec(scheme, TRAVEL))
        assertEquals(scheme.dampingRatio, spec.dampingRatio)
        assertEquals(scheme.stiffness, spec.stiffness)
        assertEquals(MOTION_REST_THRESHOLD_PX / TRAVEL, spec.visibilityThreshold)
    }

    @Test
    fun `no travel and a spec that is not a spring keep the scheme as it is`() {
        val scheme = ExpressiveMotionScheme.defaultSpatialSpec<Float>()
        assertSame(scheme, mediaFlightSpec(scheme, 0f))
        assertSame(scheme, mediaFlightSpec(scheme, MOTION_REST_THRESHOLD_PX))
        val tween = tween<Float>()
        assertSame(tween, mediaFlightSpec(tween, TRAVEL))
    }

    @Test
    fun `a long flight rests within the floor of ADR 0053, after the scheme stops short of the target`() {
        fun restNanos(spec: FiniteAnimationSpec<Float>) =
            spec
                .vectorize(Float.VectorConverter)
                .getDurationNanos(AnimationVector(0f), AnimationVector(1f), AnimationVector(0f))

        val scheme = ExpressiveMotionScheme.defaultSpatialSpec<Float>()
        assertTrue(restNanos(mediaFlightSpec(scheme, TRAVEL)) <= MAX_REST_NANOS)
        assertTrue(restNanos(scheme) < restNanos(mediaFlightSpec(scheme, TRAVEL)))
    }

    @Test
    fun `a hold moves the photo with an offset or a scale and not with a scrim or a velocity alone`() {
        assertFalse(MediaFlightHold.None.moves)
        assertTrue(MediaFlightHold(Offset(0f, 1f), 1f).moves)
        assertTrue(MediaFlightHold(Offset.Zero, 0.95f).moves)
        assertTrue(MediaFlightHold(Offset(-3f, 0f), 0.95f).moves)
        assertFalse(MediaFlightHold(Offset.Zero, 1f, scrim = 0.4f).moves)
        assertFalse(MediaFlightHold(Offset.Zero, 1f, velocity = Offset(0f, 900f)).moves)
    }

    @Test
    fun `a throw towards the bubble starts the flight back at its part along the way, as negative progress`() {
        val way = BUBBLE.picture.center - VIEWER.picture.center
        val velocity = Offset(way.x * 10f, way.y * 10f)

        val thrown = holdAt(velocity).thrownTowards(BUBBLE, VIEWER)

        assertEquals(-(velocity.x * way.x + velocity.y * way.y) / way.getDistanceSquared(), thrown, DELTA)
        assertEquals(-10f, thrown, DELTA)
        assertEquals(-5f, holdAt(Offset(way.x * 5f, way.y * 5f)).thrownTowards(BUBBLE, VIEWER), DELTA)
    }

    @Test
    fun `only the part of a throw along the way counts`() {
        val way = BUBBLE.picture.center - VIEWER.picture.center
        // The way's unit direction with a sideways part added: the sideways part adds nothing.
        val along = Offset(way.x * 4f, way.y * 4f)
        val sideways = Offset(-way.y * 7f, way.x * 7f)

        assertEquals(-4f, holdAt(along + sideways).thrownTowards(BUBBLE, VIEWER), DELTA)
    }

    @Test
    fun `a throw away from the bubble starts the flight at rest`() {
        val way = BUBBLE.picture.center - VIEWER.picture.center

        assertEquals(0f, holdAt(Offset(-way.x, -way.y)).thrownTowards(BUBBLE, VIEWER), DELTA)
        assertEquals(0f, holdAt(Offset(1000f, 3000f)).thrownTowards(BUBBLE, VIEWER), DELTA)
    }

    @Test
    fun `a throw across the way and a hold with no velocity start the flight at rest`() {
        // The way is (-100, -300): (300, -100) is square to it. Its dot product is 0, which the formula negates to -0.
        assertEquals(0f, holdAt(Offset(300f, -100f)).thrownTowards(BUBBLE, VIEWER), DELTA)
        assertEquals(0f, holdAt(Offset.Zero).thrownTowards(BUBBLE, VIEWER), DELTA)
    }

    @Test
    fun `a bubble and a held end that share their centre have no way to be thrown along`() {
        assertEquals(0f, holdAt(Offset(-800f, 600f)).thrownTowards(BUBBLE, BUBBLE), DELTA)
    }

    @Test
    fun `the throw is measured from the held end, so a hold that moved the photo changes the way`() {
        val hold = MediaFlightHold(Offset(0f, -450f), 1f, velocity = Offset(0f, 900f))
        val held = VIEWER.held(hold)

        // Held at (300, 0) the bubble's centre (200, 150) is down and to the left: a throw down is towards it.
        assertEquals(-900f * 150f / 32_500f, hold.thrownTowards(BUBBLE, held), DELTA)
        // From where the viewer rests, the bubble is above it: the same throw is away.
        assertEquals(0f, hold.thrownTowards(BUBBLE, VIEWER), DELTA)
    }

    private fun holdAt(velocity: Offset) = MediaFlightHold(Offset.Zero, 1f, velocity = velocity)

    private fun assertFrame(
        picture: Rect,
        visible: Rect,
        corners: MediaFlightCorners,
    ) {
        assertRect(picture, frame.picture.rect())
        assertRect(visible, frame.visible.rect())
        val expected = floatArrayOf(corners.topLeft, corners.topRight, corners.bottomRight, corners.bottomLeft)
        assertArrayEquals(expected, frame.corners, DELTA)
    }

    private fun MutableRect.rect() = Rect(left, top, right, bottom)

    private fun assertRect(
        expected: Rect,
        actual: Rect,
    ) {
        assertArrayEquals(
            floatArrayOf(expected.left, expected.top, expected.right, expected.bottom),
            floatArrayOf(actual.left, actual.top, actual.right, actual.bottom),
            DELTA,
        )
    }

    /** A zoom as the viewer's zoom layer applies it: a scale about the box's centre, then a move by the pan. */
    private data class Zoom(
        val scale: Float,
        val pan: Offset,
    )

    private companion object {
        const val DELTA = 0.001f
        const val TRAVEL = 1500f
        const val MAX_REST_NANOS = 600_000_000L
        val BUBBLE =
            MediaFlightEnd(
                picture = Rect(0f, 0f, 400f, 300f),
                visible = Rect(20f, 40f, 380f, 260f),
                corners = MediaFlightCorners(28f, 24f, 8f, 4f),
            )
        val VIEWER = MediaFlightEnd(Rect(100f, 200f, 500f, 700f))
    }
}
