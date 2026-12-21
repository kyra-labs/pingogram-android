package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.keyframes

/**
 * The fade of a screen a predictive back gesture leaves ([predictiveBackPopExit]). Over the time [scale] takes to
 * shrink it, it stays opaque until [PREDICTIVE_BACK_FADE_FROM] of that time, then fades out in step with the rest. Its
 * length comes from the spring, so the fade and the scale end together and the gesture's progress maps onto both alike.
 */
internal fun predictiveBackFade(scale: FiniteAnimationSpec<Float>): FiniteAnimationSpec<Float> {
    val nanos =
        scale
            .vectorize(Float.VectorConverter)
            .getDurationNanos(
                AnimationVector1D(1f),
                AnimationVector1D(PREDICTIVE_BACK_MIN_SCALE),
                AnimationVector1D(0f),
            )
    val millis = (nanos / NANOS_PER_MILLI).toInt().coerceAtLeast(1)
    return keyframes {
        durationMillis = millis
        1f at (millis * PREDICTIVE_BACK_FADE_FROM).toInt()
    }
}

/**
 * How far into a page's predictive back transition its screen stays opaque: 70%, so a held gesture never fades it and
 * the rest of the fade plays mostly after the release.
 */
internal const val PREDICTIVE_BACK_FADE_FROM = 0.7f

private const val NANOS_PER_MILLI = 1_000_000L

/**
 * How far aside a surface that a predictive back gesture has brought down to [scale] ([predictiveBackScale]) has moved,
 * of the [range] it moves in all (§5): in step with its scale.
 */
fun predictiveBackShift(
    scale: Float,
    range: Float,
): Float = range * (1f - scale) / (1f - PREDICTIVE_BACK_MIN_SCALE)
