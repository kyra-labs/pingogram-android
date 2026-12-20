package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.toSize

/**
 * The media box of the viewer's page for message [messageId], laid out where the media rests in the viewer
 * (`docs/adr/0053-media-viewer-flight.md`, decisions 3 and 4). It is where that message's flight ends, and while the
 * flight is on its way, in or out, the box draws its content at the flight's frame, in the draw phase: nothing is
 * measured to moving bounds. Until it has a picture to draw ([mediaFlightPagePicture], or the very bitmap that is
 * flying) it draws nothing and the host's still flies; from then it flies itself and the still stops. Without a flight
 * for it, it changes nothing.
 */
fun Modifier.mediaFlightPage(messageId: Long): Modifier = this then MediaFlightPageElement(messageId)

/**
 * How far to the side of where it is drawn, in pixels, the content here is placed: an overlay whose media flies back
 * is out of every touch's way that far while it leaves, and the page reads where it is from the window.
 */
internal val LocalMediaPageShift = compositionLocalOf { 0 }

private data class MediaFlightPageElement(
    val messageId: Long,
) : ModifierNodeElement<MediaFlightPageNode>() {
    override fun create() = MediaFlightPageNode(messageId)

    override fun update(node: MediaFlightPageNode) {
        node.messageId = messageId
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaFlightPage"
        properties["messageId"] = messageId
    }
}

/** A viewer's page as its flight's end and its follower ([mediaFlightPage]). */
internal class MediaFlightPageNode(
    var messageId: Long,
) : Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var flight: MediaFlight? = null
    private var coordinates: LayoutCoordinates? = null
    private val follower = MediaFlightFollower()
    private var faded: GraphicsLayer? = null

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        flight = currentValueOf(LocalMediaFlight)
    }

    override fun onDetach() {
        faded?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        faded = null
        if (flight?.page === this) flight?.page = null
        flight = null
        coordinates = null
    }

    /** Where the media rests in the viewer: this box in the window, whole, with square corners. */
    fun end(): MediaFlightEnd? =
        coordinates?.takeIf { it.isAttached }?.let { MediaFlightEnd(Rect(it.drawnInWindow(), it.size.toSize())) }

    /** Where this box is drawn in the window: where it is placed, without the shift of an overlay that is leaving. */
    private fun LayoutCoordinates.drawnInWindow(): Offset =
        positionInWindow() - Offset(currentValueOf(LocalMediaPageShift).toFloat(), 0f)

    override fun ContentDrawScope.draw() {
        val flight = flight?.takeIf { it.away == messageId && it.phase != MediaFlightPhase.Idle }
        if (flight == null) {
            drawContent()
        } else {
            flight.page = this@MediaFlightPageNode
            val still = flight.still
            // Not once it has landed: from there the bubble's own picture flies, and this page draws nothing.
            if (still != null && !flight.landed && shows(still)) flight.still = null
            if (flight.still == null) drawFollowing(flight)
        }
    }

    /**
     * The content at the flight's frame while it opens or closes or the finger holds it; as it is laid out while the
     * flight rests open.
     */
    private fun ContentDrawScope.drawFollowing(flight: MediaFlight) {
        val moving = flight.phase != MediaFlightPhase.Open || flight.hold.moves
        val placed = coordinates?.takeIf { moving && flight.frame(follower.frame) }
        if (placed == null) {
            drawContent()
        } else {
            val content = this
            var recorded = false
            follower.origin = placed.drawnInWindow()
            with(follower) {
                draw(flight) { picture, alpha ->
                    translate(picture.left, picture.top) {
                        scale(picture.width / size.width, picture.height / size.height, Offset.Zero) {
                            if (alpha >= 1f) {
                                content.drawContent()
                            } else {
                                // Recorded once a frame, and only in a frame that has a part over the bars.
                                val faded = fadedLayer()
                                if (!recorded) faded.record { content.drawContent() }
                                recorded = true
                                faded.alpha = alpha
                                drawLayer(faded)
                            }
                        }
                    }
                }
                ride(flight)
            }
        }
    }

    /**
     * The content as drawn over the conversation's bars: each of its draws at the layer's alpha (`ModulateAlpha`),
     * so no buffer is rendered for it.
     */
    private fun fadedLayer(): GraphicsLayer =
        faded ?: requireGraphicsContext().createGraphicsLayer().also {
            it.compositingStrategy = CompositingStrategy.ModulateAlpha
            faded = it
        }

    /** Whether this page has a picture to draw in [still]'s place: one of its own, or [still] itself. */
    private fun shows(still: ImageBitmap): Boolean {
        var shows = false
        traverseDescendants(MEDIA_FLIGHT_PAGE_PICTURE_KEY) { node ->
            shows = (node as MediaFlightPagePictureNode).shown()
            if (shows) TraverseDescendantsAction.CancelTraversal else TraverseDescendantsAction.ContinueTraversal
        }
        if (!shows) {
            traverseDescendants(MEDIA_ORIGIN_PICTURE_KEY) { node ->
                shows = (node as MediaOriginPictureNode).picture() === still
                if (shows) TraverseDescendantsAction.CancelTraversal else TraverseDescendantsAction.ContinueTraversal
            }
        }
        return shows
    }
}
