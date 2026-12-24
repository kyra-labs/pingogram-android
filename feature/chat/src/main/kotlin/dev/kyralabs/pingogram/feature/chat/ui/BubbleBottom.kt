package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.unit.Density

/**
 * Where a message's bubble ends in the layout around it, above its reaction badges ([WithReactionBadges]) and its
 * label ([WithFooter]): the sender's avatar and the share button line up with it. That layout [set]s it as it measures
 * and has its [modifier]; the one around it reads it ([bubbleBottomOf]).
 *
 * Not an alignment line: asking for one makes Compose place everything under it, also content that changed and is not
 * measured again yet, which crashes.
 */
internal class BubbleBottom {
    /** Hands this to the layout around the one that has it. */
    val modifier: Modifier = BubbleBottomElement(this)

    // Compose measures twice in a shared transition layout: ahead, as things will be, then as they are.
    private val ahead = Measurement()
    private val actual = Measurement()
    private val movedAlone = mutableStateOf(Unit, neverEqualPolicy())

    /** The bubble ends at [bottom] in this layout, now [height] tall. */
    fun set(
        scope: IntrinsicMeasureScope,
        bottom: Int,
        height: Int,
    ) {
        val measurement = measurement(scope)
        // Compose measures the layout around this one again when the height changes, but not when only the bottom does.
        if (bottom != measurement.bottom && height == measurement.height) movedAlone.value = Unit
        measurement.bottom = bottom
        measurement.height = height
    }

    fun get(scope: IntrinsicMeasureScope): Int {
        movedAlone.value
        return measurement(scope).bottom
    }

    private fun measurement(scope: IntrinsicMeasureScope) = if (scope.isLookingAhead) ahead else actual

    private class Measurement {
        var bottom = 0
        var height = 0
    }
}

/** Where the bubble in [content], which this scope has just measured, ends: at its bottom, unless it says otherwise. */
internal fun IntrinsicMeasureScope.bubbleBottomOf(content: Placeable): Int =
    (content.parentData as? BubbleBottom)?.get(this) ?: content.height

private data class BubbleBottomElement(
    private val bottom: BubbleBottom,
) : ModifierNodeElement<BubbleBottomNode>() {
    override fun create() = BubbleBottomNode(bottom)

    override fun update(node: BubbleBottomNode) {
        node.bottom = bottom
    }
}

private class BubbleBottomNode(
    var bottom: BubbleBottom,
) : Modifier.Node(),
    ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any = bottom
}
