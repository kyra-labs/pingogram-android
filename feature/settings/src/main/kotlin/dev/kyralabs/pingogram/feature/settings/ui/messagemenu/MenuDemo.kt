package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Stable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Where the menu of a drawn phone ([MenuSample]) is, read in the draw phase only: at rest it is open. [play] closes it
 * as a finger's dot presses the message, then opens it again as the finger leaves.
 */
@Stable
internal class MenuDemo {
    private val press = Animatable(0f)
    private val move = Animatable(1f)
    private val fade = Animatable(1f)

    /** How far the finger's dot shows. */
    val pressed: Float get() = press.value

    /** How far the menu has grown or slid in, a little more than 1 where the spring overshoots. */
    val opened: Float get() = move.value.coerceAtLeast(0f)

    /** How far the scrim and the menu show. */
    val shown: Float get() = fade.value

    /** Plays once, moving on [motion]'s default spatial spring and fading on its default effects spring. */
    suspend fun play(motion: MotionScheme) {
        step(motion, pressed = 1f, open = 0f)
        step(motion, pressed = 0f, open = 1f)
    }

    private suspend fun step(
        motion: MotionScheme,
        pressed: Float,
        open: Float,
    ) = coroutineScope {
        launch { press.animateTo(pressed, motion.defaultEffectsSpec()) }
        launch { move.animateTo(open, motion.defaultSpatialSpec()) }
        launch { fade.animateTo(open, motion.defaultEffectsSpec()) }
    }
}
