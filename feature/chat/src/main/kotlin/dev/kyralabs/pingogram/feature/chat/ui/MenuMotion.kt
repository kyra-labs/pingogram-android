package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import dev.kyralabs.pingogram.core.ui.trace.MessageMenuTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Opens the menu of [motion] as it is composed. However it leaves (its own close, or the actions closing elsewhere),
 * nothing stays lifted or blurred in [lift].
 */
@Composable
internal fun OpenMenu(
    motion: MenuMotion,
    lift: MessageLiftState,
) {
    DisposableEffect(motion) {
        motion.open()
        onDispose { lift.clear() }
    }
}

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

    private var opening: Job? = null
    private var fade: Job? = null

    /**
     * Opens the menu, called as it is composed. The springs start only once that frame is drawn, which costs the most:
     * all of the menu is in it, as good as transparent ([UNSEEN]), as nothing is drawn of what is fully transparent.
     * The next frame changes that a little, so it is drawn too, and so waits for the first one's drawing to end.
     */
    fun open() {
        lift.visibility = UNSEEN
        opening =
            scope.launch {
                withFrameNanos { lift.visibility = UNSEEN / 2 }
                fade = scope.launch { fadeTo(1f, motionScheme.defaultEffectsSpec()) }
                scope.launch { pop.animateTo(1f, motionScheme.fastSpatialSpec()) }
                scope.launch { move.animateTo(1f, motionScheme.defaultSpatialSpec()) }
                scope.launch { endTrace() }
            }
    }

    /**
     * Ends [MessageMenuTrace] once the menu shows ([MessageLiftState.visibility] past [UNSEEN]): as the frame after the
     * first one with anything of it to see starts, so that one has been drawn.
     */
    private suspend fun endTrace() {
        snapshotFlow { lift.visibility > UNSEEN }.first { it }
        withFrameNanos { }
        MessageMenuTrace.end()
    }

    /**
     * Closes the menu around the message in [window], then does [then]. A tall message ends exactly over its original,
     * without the spring's bounce: where the user scrolled the two, its text stays and only its edges open.
     */
    fun close(
        window: LiftedWindow,
        then: () -> Unit,
    ) {
        if (closing) return
        closing = true
        window.settle()
        scope.launch { window.stopScroll() }
        // Closed before it showed, it opens no more.
        MessageMenuTrace.end()
        opening?.cancel()
        fade?.cancel()
        if (window.tall != null) move.updateBounds(lowerBound = 0f)
        val returning = scope.launch { move.animateTo(0f, motionScheme.fastSpatialSpec()) }
        scope.launch {
            fadeTo(0f, motionScheme.fastEffectsSpec())
            // Removed before it is back, a moved message would snap the rest of the way into its place.
            if (window.moved) returning.join()
            then()
        }
    }

    /**
     * How opaque the copy in [window] is. A tall message's fades in and out over its original, at the very start of the
     * way, as the two are the same there but for what floats over the list, such as its jump button.
     */
    fun alphaOf(window: LiftedWindow): Float =
        if (window.tall == null) 1f else (move.value / CROSS_FADE).coerceIn(0f, 1f)

    private suspend fun fadeTo(
        target: Float,
        spec: AnimationSpec<Float>,
    ) = animate(lift.visibility, target, animationSpec = spec) { value, _ -> lift.visibility = value }

    private companion object {
        /** How small the reactions and the menu start, of their size. */
        const val POP_FROM = 0.8f

        /** How opaque the menu is drawn before its springs start: too little to see, but not left out as 0 would be. */
        const val UNSEEN = 0.002f

        /** The part of the way over which a tall message's copy fades in. */
        const val CROSS_FADE = 0.1f
    }
}
