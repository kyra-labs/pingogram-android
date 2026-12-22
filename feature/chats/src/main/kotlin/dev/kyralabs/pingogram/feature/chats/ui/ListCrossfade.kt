package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * `core:ui`'s `StateCrossfade` for contents as large as the screen: the same springs, but each drawing of a content
 * fades on its own ([CompositingStrategy.ModulateAlpha]) instead of the content as a whole in an offscreen buffer. The
 * renderer keeps such buffers for 10 seconds and more once the fade is over, 14 MB for each side of the chat list on a
 * 1440×3120 screen, and every start fades the chats in (`docs/adr/0055-idle-chat-list-memory-budget.md`).
 *
 * `AnimatedContent`'s own `fadeIn` and `fadeOut` cannot do this: they set the alpha on a layer of their own, with no
 * way to choose how it is drawn. So it only swaps the contents here, and [content] puts the modifier it is given,
 * which fades, on what it draws.
 *
 * What a drawing covers shows through it on the way, so a content whose drawings overlap in different colors can keep
 * the buffer: [fadesAsOne] says which. At rest both look the same.
 */
@Composable
internal fun <T> ListCrossfade(
    targetState: T,
    contentKey: (T) -> Any?,
    fadesAsOne: (T) -> Boolean,
    label: String,
    content: @Composable (state: T, fade: Modifier) -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            (EnterTransition.None togetherWith ExitTransition.None)
                .using(SizeTransform(clip = false) { _, _ -> motionScheme.defaultSpatialSpec() })
        },
        label = label,
        contentKey = contentKey,
    ) { state ->
        // AnimatedContent keeps the old content until this has run too.
        val alpha =
            transition.animateFloat(
                transitionSpec = {
                    // This side's own target, not the crossfade's.
                    if (this.targetState == EnterExitState.PostExit) {
                        motionScheme.fastEffectsSpec()
                    } else {
                        motionScheme.defaultEffectsSpec()
                    }
                },
                label = "$label fade",
            ) { if (it == EnterExitState.Visible) 1f else 0f }
        val strategy = if (fadesAsOne(state)) CompositingStrategy.Auto else CompositingStrategy.ModulateAlpha
        content(
            state,
            Modifier.graphicsLayer {
                this.alpha = alpha.value
                compositingStrategy = strategy
            },
        )
    }
}
