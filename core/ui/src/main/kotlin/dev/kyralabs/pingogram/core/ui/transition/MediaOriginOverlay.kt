package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo

/**
 * Marks what a bubble draws over its media, inside its [mediaOrigin] (a duration, a play badge): while a flight has
 * the media it rides on the flying media, at its place in it and scaled with it, fading out as the scrim comes in
 * and in as it goes (`docs/adr/0053-media-viewer-flight.md`, decision 4), so it neither vanishes at the tap nor pops
 * in at the landing. Inside a [mediaOrigin] it draws through a recording of its own (a display list, no buffer);
 * outside one it changes nothing.
 */
fun Modifier.mediaOriginOverlay(): Modifier = this then MediaOriginOverlayElement

private object MediaOriginOverlayElement : ModifierNodeElement<MediaOriginOverlayNode>() {
    override fun create() = MediaOriginOverlayNode()

    override fun update(node: MediaOriginOverlayNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaOriginOverlay"
    }

    override fun hashCode(): Int = "mediaOriginOverlay".hashCode()

    override fun equals(other: Any?): Boolean = other === this
}

/** What a bubble draws over its media ([mediaOriginOverlay]): drawn in place, or recorded for its flight. */
internal class MediaOriginOverlayNode :
    Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    TraversableNode {
    override val traverseKey: Any = MEDIA_ORIGIN_OVERLAY_KEY

    private var origin: MediaOriginNode? = null
    private var looked = false
    private var coordinates: LayoutCoordinates? = null
    private var recorded: GraphicsLayer? = null

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    override fun onDetach() {
        recorded?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        recorded = null
        origin = null
        looked = false
        coordinates = null
    }

    override fun ContentDrawScope.draw() {
        if (!looked) {
            origin = findNearestAncestor(MEDIA_ORIGIN_KEY) as? MediaOriginNode
            looked = true
        }
        val origin = origin
        if (origin == null) {
            drawContent()
        } else {
            // Recorded whenever it draws, so the frame its media leaves in has it already, whatever is drawn first;
            // each of its draws at the layer's alpha, so no buffer is rendered for it.
            val layer =
                recorded ?: requireGraphicsContext().createGraphicsLayer().also {
                    it.compositingStrategy = CompositingStrategy.ModulateAlpha
                    recorded = it
                }
            val content = this
            layer.record { content.drawContent() }
            if (!origin.isCarried()) {
                layer.alpha = 1f
                drawLayer(layer)
            }
        }
    }

    /**
     * Draws what was recorded at [alpha] where it sits in a media that has gone from [from] to [to] (the window's
     * pixels): its centre at the same part of the media's width and height, its size scaled with the media's width.
     */
    fun DrawScope.ride(
        from: MutableRect,
        to: MutableRect,
        alpha: Float,
    ) {
        val layer = recorded
        val placed = coordinates?.takeIf { it.isAttached && from.width > 0f && from.height > 0f }
        if (layer == null || placed == null) return
        val at = placed.positionInWindow()
        val scale = to.width / from.width
        val centerX = to.left + (at.x + placed.size.width / 2f - from.left) / from.width * to.width
        val centerY = to.top + (at.y + placed.size.height / 2f - from.top) / from.height * to.height
        layer.alpha = alpha
        translate(centerX - placed.size.width * scale / 2f, centerY - placed.size.height * scale / 2f) {
            scale(scale, scale, Offset.Zero) { drawLayer(layer) }
        }
    }
}

internal const val MEDIA_ORIGIN_OVERLAY_KEY = "dev.kyralabs.pingogram.core.ui.transition.MediaOriginOverlay"
