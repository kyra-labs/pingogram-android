package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.max

/** A flying media's corner radii in pixels, as the window sees them: already mirrored in right-to-left layouts. */
@Immutable
data class MediaFlightCorners(
    val topLeft: Float,
    val topRight: Float,
    val bottomRight: Float,
    val bottomLeft: Float,
) {
    companion object {
        /** No rounding: the viewer's end. */
        val Square = MediaFlightCorners(0f, 0f, 0f, 0f)
    }
}

/**
 * One end of a media's flight between its bubble and the viewer, in the window's pixels: the whole [picture]'s
 * rectangle, and the part of it that shows ([visible]) under [corners]. A bubble that crops its picture has a
 * [picture] larger than its [visible] box; the viewer shows all of it.
 */
@Immutable
data class MediaFlightEnd(
    val picture: Rect,
    val visible: Rect = picture,
    val corners: MediaFlightCorners = MediaFlightCorners.Square,
)

/** The finger's hold on the viewer's photo in a back gesture or a swipe: moved by [offset], scaled by [scale]. */
@Immutable
data class MediaFlightHold(
    val offset: Offset,
    val scale: Float,
) {
    companion object {
        /** The photo as the viewer lays it out. */
        val None = MediaFlightHold(Offset.Zero, 1f)
    }
}

/** This end as the finger holds it: scaled about the picture's centre, then moved. Its corners stay. */
internal fun MediaFlightEnd.held(hold: MediaFlightHold): MediaFlightEnd {
    if (hold == MediaFlightHold.None) return this
    val centre = picture.center

    fun Rect.held() =
        Rect(
            left = centre.x + (left - centre.x) * hold.scale + hold.offset.x,
            top = centre.y + (top - centre.y) * hold.scale + hold.offset.y,
            right = centre.x + (right - centre.x) * hold.scale + hold.offset.x,
            bottom = centre.y + (bottom - centre.y) * hold.scale + hold.offset.y,
        )
    return copy(picture = picture.held(), visible = visible.held())
}

/** The farthest any edge of the picture or of its visible part moves between [bubble] and [viewer], in pixels. */
internal fun mediaFlightTravel(
    bubble: MediaFlightEnd,
    viewer: MediaFlightEnd,
): Float {
    fun travel(
        from: Rect,
        to: Rect,
    ) = max(
        max(abs(to.left - from.left), abs(to.top - from.top)),
        max(abs(to.right - from.right), abs(to.bottom - from.bottom)),
    )
    return max(travel(bubble.picture, viewer.picture), travel(bubble.visible, viewer.visible))
}
