package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import kotlin.math.max

/**
 * Marks a bubble's media as where the flight to the viewer of message [messageId], of the chat the conversation
 * says ([LocalMediaFlightChat]), starts and ends
 * (`docs/adr/0053-media-viewer-flight.md`, decision 2). It composes nothing: the app's [MediaFlight] asks it, when a
 * flight needs them, for its bounds in the window as they are then, its corners ([shape]) and the picture it is
 * drawing (what is marked with [mediaOriginPicture] inside it). While that message's media is away
 * ([MediaFlight.away]) and has not landed, the media is not drawn here, checked in the draw phase. Without a flight in
 * the composition it does nothing.
 *
 * For a profile picture, [place] says where it is and [messageId] is the photo's id. Only the part of it that shows
 * leaves and lands ([profilePictureEnd]), less what the window or a list cuts off, and what a carousel's [mask] does,
 * in the picture's own pixels. Its [shape] may change from frame to frame, as while it is pressed.
 */
fun Modifier.mediaOrigin(
    messageId: Long,
    shape: CornerBasedShape,
    place: MediaFlightPlace = MediaFlightPlace.Message,
    mask: (() -> Rect)? = null,
): Modifier = this then MediaOriginElement(messageId, shape, place, mask)

private data class MediaOriginElement(
    val messageId: Long,
    val shape: CornerBasedShape,
    val place: MediaFlightPlace,
    val mask: (() -> Rect)?,
) : ModifierNodeElement<MediaOriginNode>() {
    override fun create() = MediaOriginNode(messageId, shape, place, mask)

    override fun update(node: MediaOriginNode) = node.update(messageId, shape, place, mask)

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaOrigin"
        properties["messageId"] = messageId
        properties["shape"] = shape
        properties["place"] = place
    }
}

/** A bubble's media, published in the flight's [MediaOrigins] while it is in the layout ([mediaOrigin]). */
internal class MediaOriginNode(
    var messageId: Long,
    private var shape: CornerBasedShape,
    place: MediaFlightPlace = MediaFlightPlace.Message,
    private var mask: (() -> Rect)? = null,
) : DelegatingNode(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode,
    TraversableNode {
    override val traverseKey: Any = MEDIA_ORIGIN_KEY

    /** Where focus goes as the media lands here. */
    val landingFocus = delegate(MediaOriginFocusNode())
    private var flight: MediaFlight? = null
    private var coordinates: LayoutCoordinates? = null

    /** What this media is published under; the chat is known once the node is placed. */
    var key = MediaFlightKey(0L, messageId, place)
        private set
    private var end: MediaFlightEnd? = null
    private var endAt = Offset.Unspecified
    private var endSize = IntSize.Zero
    private var endStill: ImageBitmap? = null
    private var endShape: CornerBasedShape? = null
    private var endDensity: Density? = null
    private var endDirection: LayoutDirection? = null
    private var shownPicture: ImageBitmap? = null
    private var placeholderPicture: ImageBitmap? = null
    private var shownDim = 0f
    private var placeholderDim = 0f
    private var endDim = 0f

    /** How much the bubble dims the picture the last [picture] found. */
    private var pictureDim = 0f

    // Kept, so asking for the picture in every frame of a flight allocates nothing.
    private val findPicture: (TraversableNode) -> TraverseDescendantsAction = { node ->
        val source = node as MediaOriginPictureNode
        val bitmap = source.picture()
        if (bitmap != null && source.placeholder) {
            if (placeholderPicture == null) placeholderDim = source.dim
            placeholderPicture = placeholderPicture ?: bitmap
        } else if (bitmap != null) {
            shownPicture = bitmap
            shownDim = source.dim
        }
        val found = shownPicture != null
        if (found) TraverseDescendantsAction.CancelTraversal else TraverseDescendantsAction.ContinueTraversal
    }

    override fun onDetach() {
        flight?.origins?.withdraw(this)
        flight = null
        coordinates = null
        end = null
        endStill = null
    }

    fun update(
        messageId: Long,
        shape: CornerBasedShape,
        place: MediaFlightPlace,
        mask: (() -> Rect)?,
    ) {
        if (messageId != this.messageId || place != key.place) {
            this.messageId = messageId
            publishAs(MediaFlightKey(key.chatId, messageId, place), flight)
        }
        this.shape = shape
        this.mask = mask
    }

    // Where it meets its flight: a node reads a composition local once it is placed, not as it attaches.
    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        val current = currentValueOf(LocalMediaFlight)
        val chatId = currentValueOf(LocalMediaFlightChat)
        if (current !== flight || chatId != key.chatId) {
            publishAs(if (chatId == key.chatId) key else key.copy(chatId = chatId), current)
        }
    }

    private fun publishAs(
        key: MediaFlightKey,
        flight: MediaFlight?,
    ) {
        this.flight?.origins?.withdraw(this)
        this.key = key
        this.flight = flight
        end = null
        flight?.origins?.publish(this)
    }

    /** Whether this media is away from its bubble, in flight or in the viewer, and has not landed. */
    private val isAway: Boolean get() = isCarried && flight?.landed != true

    /**
     * Whether the flight has this media, landed or not: what is drawn over it rides until the flight ends, as the
     * picture that flies still covers the bubble's own along the landing's overshoot.
     */
    val isCarried: Boolean get() = flight?.away == key

    override fun ContentDrawScope.draw() {
        if (isAway) {
            // Nothing of it shows, but what it draws over its media is recorded for the flight ([mediaOriginOverlay]).
            clipRect(right = 0f, bottom = 0f) { this@draw.drawContent() }
        } else {
            drawContent()
        }
    }

    /** Draws what this media draws over itself along its flight ([MediaOriginOverlayNode.ride]). */
    fun DrawScope.ride(
        from: MutableRect,
        to: MutableRect,
        alpha: Float,
    ) {
        traverseDescendants(MEDIA_ORIGIN_OVERLAY_KEY) { node ->
            with(node as MediaOriginOverlayNode) { ride(from, to, alpha) }
            TraverseDescendantsAction.ContinueTraversal
        }
    }

    /**
     * The picture this media is drawing: the first one marked inside it that is not a placeholder, else the first
     * placeholder; null while it has none. Asked of the layout as it is now, so nothing registers and nothing is stale.
     */
    fun picture(): ImageBitmap? {
        traverseDescendants(MEDIA_ORIGIN_PICTURE_KEY, findPicture)
        val picture = shownPicture ?: placeholderPicture
        pictureDim =
            if (shownPicture != null) {
                shownDim
            } else if (picture != null) {
                placeholderDim
            } else {
                0f
            }
        shownPicture = null
        placeholderPicture = null
        return picture
    }

    /**
     * This media as a flight's end, where it is in the window now; null while it is not laid out. A flight asks in
     * every frame, so the end is built again only when its bounds, picture, shape or density change. Attached but
     * not placed (its screen under an opaque overlay), it still answers, with the bounds it had when it last was
     * placed: the flight asks only while its [MediaOrigins] are placed. A profile picture's is built anew each time, as
     * its shape and what shows of it change without a word; null while nothing of it shows.
     */
    fun end(): MediaFlightEnd? {
        val placed = coordinates?.takeIf { it.isAttached }
        val at = placed?.positionInWindow()
        val still = if (placed == null) null else picture()
        if (placed == null || at == null) {
            end = null
        } else if (key.place.isProfile) {
            val density = currentValueOf(LocalDensity)
            val corners = { size: Size -> shape.flightCorners(size, density, currentValueOf(LocalLayoutDirection)) }
            end = placed.profilePictureEnd(still, mask?.invoke(), corners)?.copy(dim = pictureDim)
        } else if (end == null || !builtFrom(placed, at, still)) {
            val size = placed.size.toSize()
            val visible = Rect(at, size)
            val density = currentValueOf(LocalDensity)
            val direction = currentValueOf(LocalLayoutDirection)
            end =
                MediaFlightEnd(
                    picture = if (still == null) visible else cropFill(visible, still.width, still.height),
                    visible = visible,
                    corners = shape.flightCorners(size, density, direction),
                    dim = pictureDim,
                )
            endDim = pictureDim
            endAt = at
            endSize = placed.size
            endStill = still
            endShape = shape
            endDensity = density
            endDirection = direction
        }
        return end
    }

    /** Whether [end] was built from these bounds and this picture, with the shape and density of now. */
    private fun builtFrom(
        placed: LayoutCoordinates,
        at: Offset,
        still: ImageBitmap?,
    ): Boolean =
        endAt == at &&
            endSize == placed.size &&
            endStill === still &&
            endDim == pictureDim &&
            endShape == shape &&
            (endDensity == currentValueOf(LocalDensity) && endDirection == currentValueOf(LocalLayoutDirection))
}

/**
 * The rectangle of a whole picture of [width] by [height] that fills [box] from its centre, cropped by it at two
 * sides: where a bubble draws its picture. [box] itself for a picture without a size.
 */
internal fun cropFill(
    box: Rect,
    width: Int,
    height: Int,
): Rect =
    if (width <= 0 || height <= 0) {
        box
    } else {
        val scale = max(box.width / width, box.height / height)
        val halfWidth = width * scale / 2f
        val halfHeight = height * scale / 2f
        val center = box.center
        Rect(center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight)
    }

/** This shape's corners over a box of [size] as a flight's: in pixels, mirrored in right-to-left layouts. */
internal fun CornerBasedShape.flightCorners(
    size: Size,
    density: Density,
    layoutDirection: LayoutDirection,
): MediaFlightCorners {
    val topStart = topStart.toPx(size, density)
    val topEnd = topEnd.toPx(size, density)
    val bottomEnd = bottomEnd.toPx(size, density)
    val bottomStart = bottomStart.toPx(size, density)
    return if (layoutDirection == LayoutDirection.Ltr) {
        MediaFlightCorners(topStart, topEnd, bottomEnd, bottomStart)
    } else {
        MediaFlightCorners(topEnd, topStart, bottomStart, bottomEnd)
    }
}

internal const val MEDIA_ORIGIN_KEY = "dev.kyralabs.pingogram.core.ui.transition.MediaOrigin"
