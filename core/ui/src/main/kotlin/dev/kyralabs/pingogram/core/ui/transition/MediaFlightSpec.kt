package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import dev.kyralabs.pingogram.core.ui.theme.MOTION_REST_THRESHOLD_PX
import kotlin.math.sqrt

/**
 * [scheme]'s spring for a flight whose farthest edge moves [travelPx]: the same stiffness and damping, at rest once
 * what is left of the way is under [MOTION_REST_THRESHOLD_PX]. Any other spec, and a flight that moves nothing, keep
 * [scheme] as it is.
 */
internal fun mediaFlightSpec(
    scheme: FiniteAnimationSpec<Float>,
    travelPx: Float,
): FiniteAnimationSpec<Float> =
    if (scheme is SpringSpec<Float> && travelPx > MOTION_REST_THRESHOLD_PX) {
        spring(scheme.dampingRatio, scheme.stiffness, visibilityThreshold = MOTION_REST_THRESHOLD_PX / travelPx)
    } else {
        scheme
    }

/**
 * The fastest a throw may start a flight on [spec], in progress per second: its spring's natural frequency. A throw
 * is measured against the way to the bubble, so one let go beside the bubble would start many times faster and fly
 * far past it; at this speed a flight passes its end by a few hundredths of the way, as a hard throw from afar does.
 * A spec that is no spring takes no velocity, so any limit does.
 */
internal fun maxThrow(spec: FiniteAnimationSpec<Float>): Float =
    if (spec is SpringSpec<Float>) sqrt(spec.stiffness) else Float.MAX_VALUE
