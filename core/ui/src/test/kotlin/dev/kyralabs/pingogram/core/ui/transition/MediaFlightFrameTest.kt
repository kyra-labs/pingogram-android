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
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A flight's frame is the lerp of its two ends' rectangles, overshooting linearly past them while its corners stop at
 * the ends'; a held end scales about its picture's centre; the flight's spring rests within the pixel threshold.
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
