package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The media box of the viewer's page for message [messageId], of the chat the viewer says
 * ([LocalMediaFlightChat]), laid out where the media rests in the viewer
 * (`docs/adr/0053-media-viewer-flight.md`, decisions 3 and 4). It is where that message's flight ends, and while the
 * flight is on its way, in or out, the box draws its content at the flight's frame, in the draw phase: nothing is
 * measured to moving bounds. Until it has a picture to draw ([mediaFlightPagePicture], or the very bitmap that is
 * flying) it draws nothing and the host's still flies; from then it flies itself and the still stops. Without a
 * flight for it, it changes nothing.
 */
fun Modifier.mediaFlightPage(messageId: Long): Modifier = this then MediaFlightPageElement(messageId)

private data class MediaFlightPageElement(
    val messageId: Long,
) : ModifierNodeElement<MediaFlightPageNode>() {
    override fun create() = MediaFlightPageNode(messageId)

    override fun update(node: MediaFlightPageNode) {
        node.show(messageId)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaFlightPage"
        properties["messageId"] = messageId
    }
}

/** A viewer's page as its flight's end and its follower ([mediaFlightPage]). */
internal class MediaFlightPageNode(
    messageId: Long,
) : Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var flight: MediaFlight? = null
    private var coordinates: LayoutCoordinates? = null
    private val follower = MediaFlightFollower()
    private var faded: GraphicsLayer? = null

    // The chat is known once the node is placed.
    private var key = MediaFlightKey(0L, messageId)
    private var end: MediaFlightEnd? = null
    private var handOver: Job? = null
    private var pictures = 0
    private var shows = false

    // Kept, so asking in every frame of a flight allocates nothing.
    private val findShown: (TraversableNode) -> TraverseDescendantsAction = { node ->
        pictures++
        shows = (node as MediaFlightPagePictureNode).shown()
        if (shows) TraverseDescendantsAction.CancelTraversal else TraverseDescendantsAction.ContinueTraversal
    }
    private val findStill: (TraversableNode) -> TraverseDescendantsAction = { node ->
        pictures++
        shows = (node as MediaOriginPictureNode).picture() === flight?.still
        if (shows) TraverseDescendantsAction.CancelTraversal else TraverseDescendantsAction.ContinueTraversal
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        flight = currentValueOf(LocalMediaFlight)
        val chatId = currentValueOf(LocalMediaFlightChat)
        if (chatId != key.chatId) key = MediaFlightKey(chatId, key.mediaId)
    }

    fun show(messageId: Long) {
        if (messageId != key.mediaId) key = MediaFlightKey(key.chatId, messageId)
    }

    override fun onDetach() {
        faded?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        faded = null
        if (flight?.page === this) flight?.page = null
        flight = null
        coordinates = null
        end = null
    }

    /**
     * Where the media rests in the viewer: this box in the window, whole, with square corners. A flight asks in every
     * frame, so the end is built again only when the box has moved or changed its size.
     */
    fun end(): MediaFlightEnd? {
        val placed = coordinates?.takeIf { it.isAttached }
        val last = end?.picture
        if (placed == null) {
            end = null
        } else {
            val at = placed.drawnInWindow()
            val size = placed.size
            val same = last != null && last.topLeft == at && last.size == size.toSize()
            if (!same) end = MediaFlightEnd(Rect(at, size.toSize()))
        }
        return end
    }

    /** Where this box is drawn in the window: where it is placed, without the shift of an overlay that is leaving. */
    private fun LayoutCoordinates.drawnInWindow(): Offset =
        positionInWindow() - Offset((currentValueOf(LocalMediaPageShift)?.px ?: 0).toFloat(), 0f)

    override fun ContentDrawScope.draw() {
        val flight =
            flight?.takeIf { it.away?.isSameMedia(key) == true && it.phase != MediaFlightPhase.Idle }
        if (flight == null) {
            drawContent()
        } else {
            flight.page = this@MediaFlightPageNode
            // The still goes once this page has a picture in its place; told after the draw, not inside it. Not once
            // the media has reached its bubble, or its place in a profile: from there the picture shown there flies, to
            // the end of the bounce, and this page draws nothing.
            val waits = flight.still != null && !flight.reached
            if (waits && handOver == null && takesOver()) {
                handOver =
                    coroutineScope.launch {
                        handOver = null
                        // Compose runs this after the draw and before the next frame's callback that lands a flight.
                        if (flight.page === this@MediaFlightPageNode && !flight.reached) flight.still = null
                    }
            }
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

    /**
     * Whether this page draws in the still's place: it has a picture of its own to show, or the very bitmap that is
     * flying, or no picture at all (a video without a thumbnail), so nothing would ever come to take the still's.
     */
    private fun takesOver(): Boolean {
        pictures = 0
        shows = false
        traverseDescendants(MEDIA_FLIGHT_PAGE_PICTURE_KEY, findShown)
        if (!shows) traverseDescendants(MEDIA_ORIGIN_PICTURE_KEY, findStill)
        return shows || pictures == 0
    }
}
