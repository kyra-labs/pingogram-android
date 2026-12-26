package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The menu's motion: [open] fades the scrim and the blur in ([MessageLiftState.visibility], default effects spring),
 * grows the reactions and the menu ([pop], fast spatial spring) and moves the block into view ([move], default spatial
 * spring); [close] fades it all out on the fast effects spring, the message returning to its place on the fast spatial
 * spring, then runs what closed it, once: after the message is back where it was if it had been [moved] to fit, which
 * takes longer than the fade (`docs/DESIGN_SYSTEM.md` §5.1, Q-16), else as soon as the fade ends.
 */
@Stable
internal class MenuMotion(
    private val lift: MessageLiftState,
    private val scope: CoroutineScope,
    private val motionScheme: MotionScheme,
) {
    val pop = Animatable(POP_FROM)
    val move = Animatable(0f)
    var closing by mutableStateOf(false)
        private set

    /** Whether the block was moved to fit around the message ([MenuLayout]); set as it is placed, not observed. */
    var moved = false
    private var fade: Job? = null

    fun open() {
        fade = scope.launch { fadeTo(1f, motionScheme.defaultEffectsSpec()) }
        scope.launch { pop.animateTo(1f, motionScheme.fastSpatialSpec()) }
        scope.launch { move.animateTo(1f, motionScheme.defaultSpatialSpec()) }
    }

    fun close(then: () -> Unit) {
        if (closing) return
        closing = true
        fade?.cancel()
        val returning = scope.launch { move.animateTo(0f, motionScheme.fastSpatialSpec()) }
        scope.launch {
            fadeTo(0f, motionScheme.fastEffectsSpec())
            // Removed before it is back, a moved message would snap the rest of the way into its place.
            if (moved) returning.join()
            then()
        }
    }

    private suspend fun fadeTo(
        target: Float,
        spec: AnimationSpec<Float>,
    ) = animate(lift.visibility, target, animationSpec = spec) { value, _ -> lift.visibility = value }
}

/** How small the reactions and the menu start, of their size. */
private const val POP_FROM = 0.8f
