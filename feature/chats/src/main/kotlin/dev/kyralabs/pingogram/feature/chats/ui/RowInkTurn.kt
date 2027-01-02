package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Turns [ink] to the color of the row's `secondaryContainer` and back, in one step, as the list item's container is so
 * far on its way that what the row shows is best read in either color ([RowInkTurnTokens]). Faded along with the
 * container, it would have the container's own color once on the way.
 *
 * The container is on its way from when the row is highlighted ([RowInk.isHighlighted]) or its [interactions] say that
 * it is dragged, and back from when neither holds. Material tells no one how far it is, so this goes the same way: from
 * the same frame, on the same spring. A row at rest does nothing for it, but a pinned one waits for a drag.
 *
 * @param isPinned whether the row is a pinned chat's: its container is opaque at rest and doesn't come from
 *   transparent, and only such a row can be dragged.
 */
internal fun Modifier.turnsWithContainer(
    ink: RowInk,
    isPinned: Boolean,
    interactions: InteractionSource?,
): Modifier = this then RowInkTurnElement(ink, isPinned, interactions.takeIf { isPinned })

internal object RowInkTurnTokens {
    /**
     * How far the container is, from 0 at rest to 1, as the color changes. In every color theme, light and dark, the
     * name then has at least 3:1 before and after, at every contrast.
     */
    const val OPAQUE = 0.7f

    /** The same for a container that comes from transparent: it starts slower, as its color and its alpha both move. */
    const val TRANSPARENT = 0.86f
}

private data class RowInkTurnElement(
    val ink: RowInk,
    val isPinned: Boolean,
    val interactions: InteractionSource?,
) : ModifierNodeElement<RowInkTurnNode>() {
    override fun create() = RowInkTurnNode(this)

    override fun update(node: RowInkTurnNode) = node.show(this)

    override fun InspectorInfo.inspectableProperties() {
        name = "turnsWithContainer"
    }
}

private class RowInkTurnNode(
    private var row: RowInkTurnElement,
) : Modifier.Node(),
    CompositionLocalConsumerModifierNode {
    private var isDragged = false

    /** How far the container is, and how fast it goes. */
    private var way = 0f
    private var speed = 0f

    private var listening: Job? = null
    private var turning: Job? = null

    private val goal get() = if (row.ink.isHighlighted || isDragged) 1f else 0f

    fun show(row: RowInkTurnElement) {
        val last = this.row
        this.row = row
        if (!isAttached) return
        if (!row.ink.isOfSameRow(last.ink)) return start()
        if (row.interactions != last.interactions) listen()
        if (row.ink.isHighlighted != last.ink.isHighlighted) turn()
    }

    override fun onAttach() = start()

    /** At the goal at once, as the list item of a row that first shows. */
    private fun start() {
        turning?.cancel()
        isDragged = false
        way = goal
        speed = 0f
        row.ink.isOnContainer = row.ink.isHighlighted
        listen()
    }

    private fun listen() {
        listening?.cancel()
        val interactions = row.interactions
        if (interactions == null) {
            // Unpinned in the hand, by another device: the end of the drag is for no one.
            if (isDragged) drag(false)
            return
        }
        listening =
            coroutineScope.launch {
                interactions.interactions.collect { interaction ->
                    when (interaction) {
                        is DragInteraction.Start -> drag(true)
                        is DragInteraction.Stop, is DragInteraction.Cancel -> drag(false)
                    }
                }
            }
    }

    private fun drag(isDragged: Boolean) {
        this.isDragged = isDragged
        turn(isComposed = false)
    }

    /** Goes to where the container goes. Before it does, the list item composes, unless it [isComposed]. */
    private fun turn(isComposed: Boolean = true) {
        coroutineScope.launch {
            if (!isComposed) withFrameNanos { }
            turning?.cancel()
            turning = coroutineContext.job
            val spec = currentValueOf(MaterialTheme.LocalMaterialTheme).motionScheme.defaultEffectsSpec<Float>()
            animate(way, goal, speed, spec) { value, velocity ->
                way = value
                speed = velocity
                row.ink.isOnContainer = value >= turningPoint
            }
        }
    }

    private val turningPoint get() = if (row.isPinned) RowInkTurnTokens.OPAQUE else RowInkTurnTokens.TRANSPARENT
}
