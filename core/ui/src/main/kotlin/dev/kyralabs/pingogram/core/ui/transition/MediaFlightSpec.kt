package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import dev.kyralabs.pingogram.core.ui.theme.MOTION_REST_THRESHOLD_PX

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
