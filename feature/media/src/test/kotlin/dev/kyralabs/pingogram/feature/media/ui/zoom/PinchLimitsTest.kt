package dev.kyralabs.pingogram.feature.media.ui.zoom

import androidx.compose.ui.hapticfeedback.HapticFeedbackType.Companion.SegmentTick
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What a pinch feels like where a picture zooms no further ([PinchLimits]). */
class PinchLimitsTest {
    private val haptics = RecordingHaptics()
    private val limits = PinchLimits(haptics)

    @Test
    fun `each limit ticks once in a gesture, however the fingers tremble there`() {
        pinch(1f, 2f, 4.9f)
        assertEquals(emptyList<Any>(), haptics.played)

        pinch(4.9f, 5f, 5f, 4.99f, 5f)
        assertEquals(listOf(SegmentTick), haptics.played)

        pinch(5f, 3f, 1f, 1f, 1.01f, 1f)
        assertEquals(List(2) { SegmentTick }, haptics.played)

        limits.start()
        pinch(1f, 5f)
        assertEquals(List(3) { SegmentTick }, haptics.played)
    }

    @Test
    fun `a picture that is at a limit already does not tick`() {
        pinch(1f, 1f, 1f)

        assertEquals(emptyList<Any>(), haptics.played)
    }

    /** One pinch step after another, through these scales. */
    private fun pinch(vararg scales: Float) =
        scales.toList().zipWithNext { from, to -> limits.zoomed(from, to, 1f..5f) }
}
