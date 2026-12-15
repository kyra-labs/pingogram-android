package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * How a side of a container transform fades while the shared bounds move. A side faded by `sharedBounds`' own enter
 * and exit is drawn into an offscreen buffer for every frame its alpha is below 1; [Above] and [Opaque] leave those
 * out, so a photo's two sides need none (`docs/audit/m3-expressive-full-audit-2026-12.md`, MV-01).
 */
internal enum class SharedFade {
    /** Both sides crossfade on the default effects spring, as two different contents (a button, a screen) need. */
    Crossfade,

    /** Drawn above the other side and faded in the draw phase ([fadedInDraw]): a bubble's photo above the viewer's. */
    Above,

    /** Never faded: the viewer's photo, the same picture as the bubble's, which covers it as it fades. */
    Opaque,
    ;

    /** How this side comes in through the shared bounds' own fade, on [effects]. */
    fun enter(effects: FiniteAnimationSpec<Float>): EnterTransition =
        if (this == Crossfade) fadeIn(effects) else EnterTransition.None

    /** How this side goes through the shared bounds' own fade, on [effects]. */
    fun exit(effects: FiniteAnimationSpec<Float>): ExitTransition =
        if (this == Crossfade) fadeOut(effects) else ExitTransition.None

    /** Where this side is drawn among the shared content while the bounds move: [Above] over the other side. */
    val zIndexInOverlay: Float get() = if (this == Above) 1f else 0f
}

/**
 * This content with its alpha following [visibilityScope] on the fast effects spring, read in the draw phase, each
 * draw's alpha multiplied ([CompositingStrategy.ModulateAlpha]) instead of the content drawn into a buffer first.
 */
@Composable
internal fun Modifier.fadedInDraw(visibilityScope: AnimatedVisibilityScope): Modifier {
    val spec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val alpha =
        visibilityScope.transition.animateFloat(transitionSpec = { spec }, label = "sharedMediaFade") {
            if (it == EnterExitState.Visible) 1f else 0f
        }
    return graphicsLayer {
        this.alpha = alpha.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}
