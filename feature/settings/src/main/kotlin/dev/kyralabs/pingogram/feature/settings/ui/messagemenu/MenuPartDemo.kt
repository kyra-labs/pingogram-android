package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Stable
import dev.kyralabs.pingogram.feature.settings.ui.demo.ChoiceDemo
import dev.kyralabs.pingogram.feature.settings.ui.demo.SwitchDemo
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * A part of the drawn menus, there while it is [on], read in the draw phase only: what makes room for it moves on
 * [motion]'s default spatial spring, and it fades on the default effects one.
 */
@Stable
internal class MenuPartDemo(
    on: Boolean,
    motion: MotionScheme,
) : ChoiceDemo<Boolean> {
    private val move = SwitchDemo(on, motion.defaultSpatialSpec())
    private val fade = SwitchDemo(on, motion.defaultEffectsSpec())

    /** How much of its room it takes, a little past 0 and 1 where the spring overshoots. */
    val room: Float get() = move.shown

    /** How far it shows. */
    val shown: Float get() = fade.shown

    override suspend fun rest(choice: Boolean) {
        move.rest(choice)
        fade.rest(choice)
    }

    override suspend fun play(choice: Boolean) {
        coroutineScope {
            launch { move.play(choice) }
            launch { fade.play(choice) }
        }
    }
}
