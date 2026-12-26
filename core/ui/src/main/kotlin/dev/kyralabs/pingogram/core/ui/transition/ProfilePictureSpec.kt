package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.MotionScheme

/**
 * The spring profile pictures move on, and nothing else: as they open, are let go, close and land. It bounces more
 * than the scheme's default spatial spring, whose stiffness it has (owner decision, `docs/DESIGN_SYSTEM.md` §5).
 */
fun MotionScheme.profilePictureSpec(): FiniteAnimationSpec<Float> {
    val scheme = defaultSpatialSpec<Float>()
    return if (scheme is SpringSpec<Float>) spring(PROFILE_PICTURE_DAMPING, scheme.stiffness) else scheme
}

private const val PROFILE_PICTURE_DAMPING = 0.7f
