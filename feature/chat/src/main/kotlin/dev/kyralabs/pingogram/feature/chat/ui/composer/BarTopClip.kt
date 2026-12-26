package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * Cuts what draws up to the bar's edges in the column at its top off at the upper corners of [bar], as round as they
 * are in that frame and as far above this as they are. [ComposerBarSurface] cuts nothing off itself, for the button
 * that grows past the bar's edges while it records.
 */
internal fun Modifier.clipToBarTop(bar: BarShape): Modifier = this then BarTopClipElement(bar)

private data class BarTopClipElement(
    private val bar: BarShape,
) : ModifierNodeElement<BarTopClipNode>() {
    override fun create() = BarTopClipNode(bar)

    override fun update(node: BarTopClipNode) {
        node.bar = bar
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "clipToBarTop"
        properties["bar"] = bar
    }
}

private class BarTopClipNode(
    var bar: BarShape,
) : Modifier.Node(),
    LayoutAwareModifierNode,
    DrawModifierNode {
    /** How far this lies below the bar's top edge, under the strips, in pixels. */
    private var offset by mutableFloatStateOf(0f)
    private val path = Path()

    override fun onPlaced(coordinates: LayoutCoordinates) {
        offset = coordinates.positionInParent().y
    }

    override fun ContentDrawScope.draw() {
        val radius = bar.radius(size, this)
        path.rewind()
        // Two radii past the bottom: only the upper corners cut, and both fit however little of the menu shows.
        path.addRoundRect(RoundRect(0f, -offset, size.width, size.height + 2 * radius, CornerRadius(radius)))
        clipPath(path) { this@draw.drawContent() }
    }
}
