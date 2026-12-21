package dev.kyralabs.pingogram.core.ui.theme

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * How far aside a surface a predictive back gesture shrinks has moved: nothing at full scale, the whole range at the
 * gesture's smallest scale ([PREDICTIVE_BACK_MIN_SCALE]), and in proportion to the scale it has lost in between.
 */
class PredictiveBackShiftTest {
    @Test
    fun `a surface at full scale has not moved`() {
        assertEquals(0f, predictiveBackShift(1f, RANGE), DELTA)
    }

    @Test
    fun `a surface at the smallest scale has moved the whole range`() {
        assertEquals(RANGE, predictiveBackShift(PREDICTIVE_BACK_MIN_SCALE, RANGE), DELTA)
    }

    @Test
    fun `a surface half way to the smallest scale has moved half the range`() {
        assertEquals(RANGE / 2f, predictiveBackShift(0.95f, RANGE), DELTA)
    }

    @Test
    fun `the shift grows as the scale shrinks and is nothing for a range of nothing`() {
        val shifts = listOf(1f, 0.98f, 0.95f, 0.92f, 0.9f).map { predictiveBackShift(it, RANGE) }

        assertTrue(shifts.zipWithNext().all { (a, b) -> b > a }, "not growing: $shifts")
        assertEquals(0f, predictiveBackShift(0.9f, 0f), DELTA)
    }

    @Test
    fun `the gesture's own scale at its end moves the whole range`() {
        assertEquals(RANGE, predictiveBackShift(predictiveBackScale(1f), RANGE), DELTA)
        assertEquals(0f, predictiveBackShift(predictiveBackScale(0f), RANGE), DELTA)
    }

    private companion object {
        const val RANGE = 40f
        const val DELTA = 0.001f
    }
}
