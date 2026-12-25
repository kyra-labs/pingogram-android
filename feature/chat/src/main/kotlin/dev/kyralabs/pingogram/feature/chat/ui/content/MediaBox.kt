package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth

/**
 * Sizes a photo or video of [width] × [height] (any unit) as a message shows it: at most [maxWidth] wide, or with
 * [fillsWidth] all the width there is ([maxWidth] where nothing limits it), and as tall as its aspect ratio makes
 * it at that width ([mediaDisplayHeight]) within [minSize] and [maxHeight]. The height follows the width the layout
 * really gives, a bubble narrower than [maxWidth] included, and is known from the message alone, before any image
 * loads.
 */
internal fun Modifier.mediaBox(
    width: Int,
    height: Int,
    maxHeight: Dp,
    minSize: Dp,
    maxWidth: Dp,
    fillsWidth: Boolean = false,
): Modifier = this then MediaBoxElement(width, height, maxWidth, maxHeight, minSize, fillsWidth)

private data class MediaBoxElement(
    val width: Int,
    val height: Int,
    val maxWidth: Dp,
    val maxHeight: Dp,
    val minSize: Dp,
    val fillsWidth: Boolean,
) : ModifierNodeElement<MediaBoxNode>() {
    override fun create() = MediaBoxNode(this)

    override fun update(node: MediaBoxNode) {
        node.box = this
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaBox"
    }
}

private class MediaBoxNode(
    var box: MediaBoxElement,
) : Modifier.Node(),
    LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val fills = box.fillsWidth && constraints.hasBoundedWidth
        val boxWidth = if (fills) constraints.maxWidth else constraints.constrainWidth(box.maxWidth.roundToPx())
        val fitting =
            mediaDisplayHeight(box.width, box.height, boxWidth, box.maxHeight.roundToPx(), box.minSize.roundToPx())
        val boxHeight = constraints.constrainHeight(fitting)
        val placeable = measurable.measure(Constraints.fixed(boxWidth, boxHeight))
        return layout(boxWidth, boxHeight) { placeable.place(0, 0) }
    }
}
