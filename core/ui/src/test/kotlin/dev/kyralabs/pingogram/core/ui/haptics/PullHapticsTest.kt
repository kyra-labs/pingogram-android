package dev.kyralabs.pingogram.core.ui.haptics

import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect.Pull
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect.Threshold
import org.junit.Assert.assertEquals
import org.junit.Test

/** The grain of a pull and its line, as [PullHaptics] asks for them. */
class PullHapticsTest {
    private val haptics = RecordingHaptics()
    private val pull = PullHaptics(haptics, step = 10f)

    @Test
    fun `the grain gets stronger with each step further, then the line is felt, and nothing after it`() {
        pullTo(4f, 9f, 10f, 15f, 20f, 50f, 100f, 130f, 200f)

        assertEquals(listOf(Pull(0.1f), Pull(0.2f), Pull(0.5f), Threshold), haptics.played)
    }

    @Test
    fun `nothing is felt on the way back, then the grain and the line again from where the finger turns`() {
        pullTo(120f)
        pullTo(150f, 90f, 60f, 40f)
        assertEquals(listOf(Threshold), haptics.played)

        pullTo(45f, 50f, 100f)
        assertEquals(listOf(Threshold, Pull(0.5f), Threshold), haptics.played)
    }

    @Test
    fun `taken where it is, past the line too, it is silent until it moves on`() {
        pull.start(distance = 150f, line = LINE)
        pullTo(150f, 160f)
        assertEquals(emptyList<Any>(), haptics.played)

        pullTo(80f, 90f)
        assertEquals(listOf(Pull(0.9f)), haptics.played)
    }

    private fun pullTo(vararg distances: Float) = distances.forEach { pull.pulledTo(it, LINE) }

    private companion object {
        const val LINE = 100f
    }
}
