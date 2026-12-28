package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.playEffects
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.dropWhile

/**
 * A drawing of what a setting's choices do (`docs/DESIGN_SYSTEM.md` §13.10, "Demos"): at rest on one of them, or on
 * its way to another. [PlayOnPick] says when it moves.
 */
internal interface ChoiceDemo<in T> {
    /** Shows [choice] at rest, at once. */
    suspend fun rest(choice: T)

    /**
     * Moves from where the drawing is, which may be halfway to another choice, to [choice], and ends as [rest] shows
     * it, within about 1.5 seconds. Moves on the motion scheme's springs, read in the layout or draw phase.
     */
    suspend fun play(choice: T)
}

/**
 * Plays [demo] once each time the user picks another [choice], then leaves it at rest: [demo] is made resting on the
 * [choice] the page opens with, so nothing moves then, and nothing repeats. A pick while it plays takes over from
 * there, so it always ends on the last one. With animations off, or while power saving holds stickers still, a pick
 * shows at rest at once.
 */
@Composable
internal fun <T> PlayOnPick(
    demo: ChoiceDemo<T>,
    choice: T,
) {
    val first = remember(demo) { choice }
    val picked by rememberUpdatedState(choice)
    val moves by rememberUpdatedState(LocalAnimatedStickers.current?.playEffects() ?: !isReducedMotion())
    LaunchedEffect(demo) {
        snapshotFlow { picked }
            .dropWhile { it == first }
            .collectLatest { if (moves) demo.play(it) else demo.rest(it) }
    }
}
