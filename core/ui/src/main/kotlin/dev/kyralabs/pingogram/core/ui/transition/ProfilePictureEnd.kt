package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize

/**
 * A profile picture that is laid out here as a flight's end: the part of it that shows in the window, less what
 * [mask], in its own pixels, takes of it; null where nothing shows, as in a page scrolled past it. [corners] are those
 * of a box of the size it is given, in pixels. They become shares of the largest radius the part has room for
 * ([MediaFlightEnd.relativeCorners]), and none where an edge cuts the picture off.
 */
internal fun LayoutCoordinates.profilePictureEnd(
    still: ImageBitmap?,
    mask: Rect?,
    corners: (Size) -> MediaFlightCorners,
): MediaFlightEnd? {
    val box = Rect(positionInWindow(), size.toSize())
    val masked = mask?.translate(box.topLeft)?.intersect(box) ?: box
    val visible = masked.intersect(boundsInWindow())
    if (visible.width <= 0f || visible.height <= 0f) return null
    return MediaFlightEnd(
        picture = if (still == null) box else cropFill(box, still.width, still.height),
        visible = visible,
        corners = corners(masked.size).cutTo(visible, masked),
        relativeCorners = true,
    )
}

/** These corners of [masked], in pixels, as shares of what [visible], the part of it that shows, has room for. */
private fun MediaFlightCorners.cutTo(
    visible: Rect,
    masked: Rect,
): MediaFlightCorners {
    val largest = visible.minDimension / 2f
    val left = visible.left - masked.left < EDGE_PX
    val top = visible.top - masked.top < EDGE_PX
    val right = masked.right - visible.right < EDGE_PX
    val bottom = masked.bottom - visible.bottom < EDGE_PX

    fun Float.share(shows: Boolean) = if (shows) (this / largest).coerceAtMost(1f) else 0f
    return MediaFlightCorners(
        topLeft = topLeft.share(top && left),
        topRight = topRight.share(top && right),
        bottomRight = bottomRight.share(bottom && right),
        bottomLeft = bottomLeft.share(bottom && left),
    )
}

/** Less than this of a picture is not cut off: positions in the window are not exact to the last fraction. */
private const val EDGE_PX = 0.5f
