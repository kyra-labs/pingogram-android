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
 * The message menu's motion ([MessageActionsMenu]): [open] fades the scrim and the blur in
 * ([MessageLiftState.visibility], default effects spring), grows the reactions and the menu ([pop], fast spatial
 * spring) and moves the message into its room ([move], default spatial spring); [close] fades it all out on the fast
 * effects spring, the message returning to its place on the fast spatial spring, then runs what closed it, once: after
 * the message is back where it was if it had [moved], which takes longer than the fade (`docs/DESIGN_SYSTEM.md` §5.1,
 * Q-16), else as soon as the fade ends.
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

    private var fade: Job? = null

    /** Whether the message leaves by fading out where it is ([close]). */
    private var fadesInPlace by mutableStateOf(false)

    fun open() {
        fade = scope.launch { fadeTo(1f, motionScheme.defaultEffectsSpec()) }
        scope.launch { pop.animateTo(1f, motionScheme.fastSpatialSpec()) }
        scope.launch { move.animateTo(1f, motionScheme.defaultSpatialSpec()) }
    }

    /**
     * Closes the menu around the message in [window], then does [then]. A tall message ends exactly over its original,
     * without the spring's bounce, or fades out in place where the user scrolled it: its text would fly back.
     */
    fun close(
        window: LiftedWindow,
        then: () -> Unit,
    ) {
        if (closing) return
        closing = true
        fadesInPlace = window.isScrolled
        fade?.cancel()
        if (window.tall != null) move.updateBounds(lowerBound = 0f)
        val returning =
            if (fadesInPlace) null else scope.launch { move.animateTo(0f, motionScheme.fastSpatialSpec()) }
        scope.launch {
            fadeTo(0f, motionScheme.fastEffectsSpec())
            // Removed before it is back, a moved message would snap the rest of the way into its place.
            if (window.moved) returning?.join()
            then()
        }
    }

    /**
     * How opaque the copy in [window] is. A tall message's fades in and out over its original, at the very start of the
     * way, as the two are the same there but for what floats over the list, such as its jump button.
     */
    fun alphaOf(window: LiftedWindow): Float {
        if (window.tall == null) return 1f
        val over = (move.value / CROSS_FADE).coerceIn(0f, 1f)
        return if (fadesInPlace) over * lift.visibility.coerceIn(0f, 1f) else over
    }

    private suspend fun fadeTo(
        target: Float,
        spec: AnimationSpec<Float>,
    ) = animate(lift.visibility, target, animationSpec = spec) { value, _ -> lift.visibility = value }

    private companion object {
        /** How small the reactions and the menu start, of their size. */
        const val POP_FROM = 0.8f

        /** The part of the way over which a tall message's copy fades in. */
        const val CROSS_FADE = 0.1f
    }
}
