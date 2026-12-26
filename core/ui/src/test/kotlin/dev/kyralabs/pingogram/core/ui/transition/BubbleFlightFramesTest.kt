package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A chat's media flies as it did in version 2.9.1, whatever else the flight learns to carry: these are the frames of
 * its opening, and of its closing after a throw towards the bubble, recorded then. Each row is a frame, every third
 * one at 60 Hz: what shows of the picture (left, top, right, bottom), its radii (from top left, clockwise), the
 * scrim's alpha, and the bubble's dim of the picture.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class BubbleFlightFramesTest : MediaFlightSceneTest() {
    private val frames = mutableListOf<List<Float>>()

    @Test
    fun `opening from a bubble`() {
        showBubble()
        depart()

        stepUntil({ flight.phase == MediaFlightPhase.Open }) { record() }

        assertFrames(OPENING)
    }

    @Test
    fun `closing after a throw towards the bubble`() {
        showBubble()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        flight.hold = MediaFlightHold(Offset(0f, -90f), scale = 0.9f, scrim = 0.6f, velocity = Offset(-300f, -900f))
        composeRule.runOnIdle { flight.land {} }

        stepUntil({ flight.phase == MediaFlightPhase.Idle }) { record() }

        assertFrames(CLOSING)
    }

    private fun showBubble() {
        bubbleShape = RoundedCornerShape(topStart = 28f, topEnd = 24f, bottomEnd = 8f, bottomStart = 4f)
        bubbleDim = DIM
        show(bars = true)
    }

    private fun record() {
        val frame = MediaFlightFrame()
        if (!flight.frame(frame)) return
        val visible = frame.visible
        frames +=
            listOf(
                visible.left - origin.x,
                visible.top - origin.y,
                visible.right - origin.x,
                visible.bottom - origin.y,
            ) +
            frame.corners.toList() + flight.scrim + frame.dim * flight.ride
    }

    private fun assertFrames(expected: String) {
        val rows = expected.trim().lines().map { row -> row.trim().split(" ").map(String::toFloat) }
        val flown = frames.filterIndexed { index, _ -> index % EVERY == 0 }
        assertEquals(flown.joinToString("\n") { it.joinToString(" ") }, rows.size, flown.size)
        rows.zip(flown).forEachIndexed { index, (row, frame) ->
            assertArrayEquals("row $index", row.toFloatArray(), frame.toFloatArray(), DELTA)
        }
    }

    private companion object {
        const val DIM = 0.3f
        const val DELTA = 0.01f
        const val EVERY = 3

        const val OPENING = """
            40 100 160 190 28 24 8 4 0 0.3
            42.64 113.19 210.12 311.33 20.61 17.67 5.89 2.94 0.572 0.128
            46.34 131.71 280.49 481.71 10.24 8.78 2.93 1.46 0.896 0.031
            48.72 143.59 325.63 591 3.59 3.08 1.03 0.51 0.979 0.006
            49.79 148.96 346.04 640.41 0.58 0.5 0.17 0.08 1 0
            50.12 150.6 352.28 655.52 0 0 0 0 1 0
            50.14 150.71 352.71 656.57 0 0 0 0 1 0
            50.09 150.44 351.66 654.02 0 0 0 0 1 0
            50.04 150.19 350.72 651.75 0 0 0 0 1 0
            50.01 150.05 350.21 650.5 0 0 0 0 1 0
        """

        const val CLOSING = """
            65 85 335 535 0 0 0 0 0.6 0
            55.82 90.51 270.77 408.38 10.28 8.81 2.94 1.47 0.123 0.238
            47.08 95.75 209.55 287.69 20.07 17.2 5.73 2.87 0.011 0.294
            42.13 98.72 174.9 219.37 25.62 21.96 7.32 3.66 0 0.3
            40.12 99.93 160.84 191.66 27.87 23.88 7.96 3.98 0 0.3
            39.62 100.23 157.34 184.76 28 24 8 4 0 0.3
            39.67 100.2 157.68 185.43 28 24 8 4 0 0.3
            39.82 100.11 158.74 187.51 28 24 8 4 0 0.3
            39.93 100.04 159.51 189.03 28 24 8 4 0 0.3
            39.98 100.01 159.89 189.78 28 24 8 4 0 0.3
        """
    }
}
