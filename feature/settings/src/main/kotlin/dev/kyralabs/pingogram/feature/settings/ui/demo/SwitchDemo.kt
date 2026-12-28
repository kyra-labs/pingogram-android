package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Stable

/** A switch's demo, which moves on [spec] between the setting off and [on]. */
@Stable
internal class SwitchDemo(
    on: Boolean,
    private val spec: FiniteAnimationSpec<Float>,
) : ChoiceDemo<Boolean> {
    private val place = Animatable(placeOf(on))

    /** From 0, as it is with the setting off, to 1, on; on a spatial spring a little past them. */
    val shown: Float get() = place.value / ON

    override suspend fun rest(choice: Boolean) {
        place.snapTo(placeOf(choice))
    }

    override suspend fun play(choice: Boolean) {
        place.animateTo(placeOf(choice), spec)
    }

    private fun placeOf(on: Boolean) = if (on) ON else 0f

    private companion object {
        /** A spring ends within a hundredth of its target: of this, too little to see. */
        const val ON = 100f
    }
}
