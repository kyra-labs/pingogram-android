package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * Clips what this composable draws to [shape] while [enabled], both read in every draw: for a picture whose corners
 * differ and change on the way (a profile picture that is pulled to the page's width). As a flight does
 * ([MediaFlightCornerParts]) it draws the content once per part with one radius, under clips the renderer has without
 * a mask, which `Modifier.clip` needs for such corners. Touches are not clipped.
 */
fun Modifier.clipCorners(
    shape: CornerBasedShape,
    enabled: () -> Boolean,
): Modifier = this then ClipCornersElement(shape, enabled)

private data class ClipCornersElement(
    val shape: CornerBasedShape,
    val enabled: () -> Boolean,
) : ModifierNodeElement<ClipCornersNode>() {
    override fun create() = ClipCornersNode(shape, enabled)

    override fun update(node: ClipCornersNode) {
        node.shape = shape
        node.enabled = enabled
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "clipCorners"
        properties["shape"] = shape
    }
}

private class ClipCornersNode(
    var shape: CornerBasedShape,
    var enabled: () -> Boolean,
) : Modifier.Node(),
    DrawModifierNode {
    // Kept, so a frame allocates no path.
    private val parts = MediaFlightCornerParts()
    private val radii = FloatArray(MEDIA_FLIGHT_CORNERS)
    private val path = Path()

    override fun ContentDrawScope.draw() {
        if (!enabled()) {
            drawContent()
            return
        }
        val bounds = MutableRect(0f, 0f, size.width, size.height)
        val corners = shape.flightCorners(size, this, layoutDirection)
        radii[TOP_LEFT] = corners.topLeft
        radii[TOP_RIGHT] = corners.topRight
        radii[BOTTOM_RIGHT] = corners.bottomRight
        radii[BOTTOM_LEFT] = corners.bottomLeft
        parts.set(bounds, radii)
        for (part in 0 until parts.count) {
            val clip = parts.clips[part]
            clipRect(clip.left, clip.top, clip.right, clip.bottom) {
                if (parts.radii[part] > 0f) {
                    path.round(bounds, parts.radii[part])
                    clipPath(path) { this@draw.drawContent() }
                } else {
                    this@draw.drawContent()
                }
            }
        }
    }
}
