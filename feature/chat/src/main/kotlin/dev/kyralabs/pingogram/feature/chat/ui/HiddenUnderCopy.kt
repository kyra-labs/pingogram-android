package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset

/**
 * What a message shows in its row, which draws nothing while the menu's floating copy stands in for it
 * ([ActionsOpener.isCopied]), its place and size as they were. Only how opaque its layer is changes, so nothing is
 * recorded again, nor the blurred conversation around it ([blurBehindMenu]).
 */
internal fun Modifier.hiddenUnderCopy(opener: ActionsOpener?): Modifier =
    if (opener == null) this else this then HiddenUnderCopyElement(opener)

private data class HiddenUnderCopyElement(
    private val opener: ActionsOpener,
) : ModifierNodeElement<HiddenUnderCopyNode>() {
    override fun create() = HiddenUnderCopyNode(opener)

    override fun update(node: HiddenUnderCopyNode) = node.update(opener)
}

/**
 * Its layer is its own, not a `graphicsLayer` block's, to show the message again as its row leaves the list: a message
 * deleted under its menu leaves before the block would run, and the list fades out what the layer last showed.
 */
private class HiddenUnderCopyNode(
    private var opener: ActionsOpener,
) : Modifier.Node(),
    LayoutModifierNode,
    ObserverModifierNode {
    private var layer: GraphicsLayer? = null

    fun update(opener: ActionsOpener) {
        this.opener = opener
        follow()
    }

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer()
        follow()
    }

    override fun onObservedReadsChanged() = follow()

    private fun follow() = observeReads { layer?.alpha = if (opener.isCopied) 0f else 1f }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val message = measurable.measure(constraints)
        return layout(message.width, message.height) {
            layer?.let { message.placeWithLayer(IntOffset.Zero, it) } ?: message.place(IntOffset.Zero)
        }
    }

    override fun onDetach() {
        layer?.let {
            it.alpha = 1f
            requireGraphicsContext().releaseGraphicsLayer(it)
        }
        layer = null
    }
}
