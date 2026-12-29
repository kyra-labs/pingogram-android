package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * Ends this element, a selected text, where the bars over the list start ([liftViewport]): the platform shows the
 * selection's handles and toolbar only inside it, by its size alone. It keeps its place and its size in the bubble and
 * is drawn whole, so that the text goes on under the bars. Only this text is laid out again as the list scrolls it
 * under a bar.
 */
internal fun Modifier.endsAtBars(): Modifier = this then WholeTextElement then ShownTextElement

private data object WholeTextElement : ModifierNodeElement<WholeTextNode>() {
    override fun create() = WholeTextNode()

    override fun update(node: WholeTextNode) = Unit
}

private data object ShownTextElement : ModifierNodeElement<ShownTextNode>() {
    override fun create() = ShownTextNode()

    override fun update(node: ShownTextNode) = Unit
}

/** The text's whole size, which its bubble lays out, around the part the bars leave of it ([ShownTextNode]). */
private class WholeTextNode :
    Modifier.Node(),
    LayoutModifierNode,
    TraversableNode {
    override val traverseKey: Any get() = WholeTextNode

    /** What the bars cover, as of the last placement, and the text's whole height, as last measured inside. */
    var cut = VerticalCut.None
        private set
    var height = 0

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val shown = measurable.measure(constraints)
        val isFinal = !isLookingAhead
        return layout(shown.width, height) {
            if (isFinal) coordinates?.let(::cutUnderBars)
            shown.placeWithLayer(0, cut.top) {
                clip = true
                shape = Everything
            }
        }
    }

    /** Lays the text out again, in the same frame, where the bars cover more or less of it now. */
    private fun cutUnderBars(coordinates: LayoutCoordinates) {
        val now = coveredByBars(coordinates, height)
        if (now == cut) return
        cut = now
        invalidateMeasurement()
    }

    companion object
}

private class ShownTextNode :
    Modifier.Node(),
    LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val text = measurable.measure(constraints)
        val whole = findNearestAncestor(WholeTextNode) as WholeTextNode
        whole.height = text.height
        val top = whole.cut.top.coerceAtMost(text.height)
        val bottom = whole.cut.bottom.coerceAtMost(text.height - top)
        return layout(text.width, text.height - top - bottom) { text.place(0, -top) }
    }
}

/** Far beyond its element: a layer that clips to it cuts nothing off what it draws. */
private object Everything : Shape {
    private const val FAR = 10_000f

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rectangle(Rect(-FAR, -FAR, size.width + FAR, size.height + FAR))
}
