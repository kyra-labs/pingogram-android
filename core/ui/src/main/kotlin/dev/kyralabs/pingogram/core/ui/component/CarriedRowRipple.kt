package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

/**
 * Shows [content], which is or has the list item of row [id] of [state], without Material's ripple while the row is in
 * the hand, until it is down in its place (`docs/DESIGN_SYSTEM.md` §5 "Carried rows"): the list item draws no state
 * layer then, so what the row shows has all its contrast on the dragged container. Nothing in [content] composes for
 * it. Without a [state] the row isn't moved.
 */
@Composable
fun <K : Any> CarriedRowRipple(
    state: ListReorderState<K>?,
    id: K,
    content: @Composable () -> Unit,
) {
    val ripple = LocalRippleConfiguration.current
    val isHeld = (state as? CarriedReorderState<K>)?.holds(id) == true
    CompositionLocalProvider(LocalRippleConfiguration provides if (isHeld) null else ripple, content)
}

/** Whether row [id] is in the hand; composes only as that changes for this row. */
@Composable
private fun <K : Any> CarriedReorderState<K>.holds(id: K): Boolean {
    val isHeld by remember(this, id) { derivedStateOf { carry.held == rowKey(id) } }
    return isHeld
}

/**
 * What goes on at a row's list item and hasn't ended: a mouse over it, the focus, and a finger that came down on the
 * row on its way to its place. A ripple that is back ([CarriedRowRipple]) is a new one and hasn't heard of them.
 */
internal class OpenInteractions {
    private val open = mutableListOf<Interaction>()

    /** Hears [interaction]. A finger counts only if it came down while the row [isHeld], not the one that lifted it. */
    fun hear(
        interaction: Interaction,
        isHeld: Boolean,
    ) {
        when (interaction) {
            is HoverInteraction.Enter, is FocusInteraction.Focus -> open += interaction
            is PressInteraction.Press -> if (isHeld) open += interaction
            is HoverInteraction.Exit -> open -= interaction.enter
            is FocusInteraction.Unfocus -> open -= interaction.focus
            is PressInteraction.Release -> open -= interaction.press
            is PressInteraction.Cancel -> open -= interaction.press
        }
    }

    /** Ends each of them for those who hear [interactions], and begins it again. */
    suspend fun tellAgain(interactions: MutableInteractionSource) {
        for (interaction in open.toList()) {
            val end =
                when (interaction) {
                    is HoverInteraction.Enter -> HoverInteraction.Exit(interaction)
                    is FocusInteraction.Focus -> FocusInteraction.Unfocus(interaction)
                    is PressInteraction.Press -> PressInteraction.Cancel(interaction)
                    else -> continue
                }
            interactions.emit(end)
            interactions.emit(interaction)
        }
    }

    fun clear() = open.clear()
}
