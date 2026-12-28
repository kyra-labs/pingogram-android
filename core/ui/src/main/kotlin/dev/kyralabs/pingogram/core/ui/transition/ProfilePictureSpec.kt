package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.MotionScheme

/**
 * The spring profile pictures move on, and nothing else: as they open, are let go, close and land. It bounces more
 * than the scheme's default spatial spring, whose stiffness it has (owner decision, `docs/DESIGN_SYSTEM.md` §5).
 */
fun <T> MotionScheme.profilePictureSpec(): FiniteAnimationSpec<T> {
    val scheme = defaultSpatialSpec<T>()
    return if (scheme is SpringSpec<T>) spring(PROFILE_PICTURE_DAMPING, scheme.stiffness) else scheme
}

private const val PROFILE_PICTURE_DAMPING = 0.7f
