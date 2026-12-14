package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The fade of a screen a predictive back gesture leaves (`docs/DESIGN_SYSTEM.md` §5, PB-01): opaque for the first
 * [PREDICTIVE_BACK_FADE_FROM] of the scale spring's time, so the screen below never shows through it while the gesture
 * is held, then gone by the time the screen has shrunk.
 */
class PredictiveBackFadeTest {
    private val scale = ExpressiveMotionScheme.defaultSpatialSpec<Float>()
    private val fade = predictiveBackFade(scale).vectorize(Float.VectorConverter)
    private val scaleNanos =
        scale
            .vectorize(Float.VectorConverter)
            .getDurationNanos(AnimationVector1D(1f), AnimationVector1D(0.9f), AnimationVector1D(0f))
    private val fadeNanos = fade.getDurationNanos(OPAQUE, GONE, STILL)

    @Test
    fun `the fade lasts as long as the scale spring, so both follow the gesture alike`() {
        assertEquals(scaleNanos / NANOS_PER_MILLI, fadeNanos / NANOS_PER_MILLI)
    }

    @Test
    fun `the screen stays opaque until 70 percent of the way`() {
        listOf(0f, 0.25f, 0.5f, 0.69f).forEach { fraction ->
            assertEquals(1f, alphaAt(fraction), "alpha at $fraction")
        }
    }

    @Test
    fun `after that it fades out and is gone at the end`() {
        val late = listOf(0.75f, 0.85f, 0.95f).map(::alphaAt)

        assertTrue(late.zipWithNext().all { (a, b) -> b < a }, "not fading: $late")
        assertTrue(late.all { it in 0f..1f })
        assertEquals(0f, alphaAt(1f))
    }

    private fun alphaAt(fraction: Float): Float =
        fade.getValueFromNanos((fadeNanos * fraction).toLong(), OPAQUE, GONE, STILL).value

    private companion object {
        val OPAQUE = AnimationVector1D(1f)
        val GONE = AnimationVector1D(0f)
        val STILL = AnimationVector1D(0f)
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
