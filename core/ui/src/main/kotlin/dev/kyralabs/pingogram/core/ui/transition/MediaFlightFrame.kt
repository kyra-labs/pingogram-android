package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.util.lerp
import kotlin.math.max
import kotlin.math.min

/**
 * Where a flying media is in one frame. One instance lives as long as its follower and is rewritten each frame
 * ([set]), so the frame itself allocates nothing; the two ends it is set from are their owners' to keep.
 */
internal class MediaFlightFrame {
    /** The whole picture's rectangle. */
    val picture = MutableRect(0f, 0f, 0f, 0f)

    /** The part of [picture] that shows: what the picture is cropped to. */
    val visible = MutableRect(0f, 0f, 0f, 0f)

    /** The part of the picture that shows in its bubble: where the flight leaves from and lands. */
    val origin = MutableRect(0f, 0f, 0f, 0f)

    /** The radii of [visible]'s corners: top left, top right, bottom right, bottom left. */
    val corners = FloatArray(MEDIA_FLIGHT_CORNERS)

    /** How much of its brightness the bubble takes from the picture: what the flight leaves with. */
    var dim = 0f

    /**
     * The frame at [progress] of the way from [bubble] (0) to [viewer] (1). The rectangles follow a spring's overshoot
     * past either end; the corners stop at the ends' own. Relative corners ([MediaFlightEnd.relativeCorners], which a
     * bubble's end says for both) overshoot with the rectangles, between a square and a circle, and take their radius
     * from the size that shows in this frame.
     *
     * The size stops changing below [leastSize] of the way, though the place goes on, and [bow] moves it all.
     */
    fun set(
        bubble: MediaFlightEnd,
        viewer: MediaFlightEnd,
        progress: Float,
        leastSize: Float = Float.NEGATIVE_INFINITY,
        bow: Offset = Offset.Zero,
    ) {
        val sized = max(progress, leastSize)
        picture.setLerp(bubble.picture, viewer.picture, sized)
        visible.setLerp(bubble.visible, viewer.visible, sized)
        if (sized != progress || bow != Offset.Zero) {
            val past = (viewer.visible.center - bubble.visible.center) * (progress - sized)
            picture.translate(past + bow)
            visible.translate(past + bow)
        }
        origin.set(bubble.visible.left, bubble.visible.top, bubble.visible.right, bubble.visible.bottom)
        dim = bubble.dim
        val within = if (bubble.relativeCorners) progress else progress.coerceIn(0f, 1f)
        corners[TOP_LEFT] = lerp(bubble.corners.topLeft, viewer.corners.topLeft, within)
        corners[TOP_RIGHT] = lerp(bubble.corners.topRight, viewer.corners.topRight, within)
        corners[BOTTOM_RIGHT] = lerp(bubble.corners.bottomRight, viewer.corners.bottomRight, within)
        corners[BOTTOM_LEFT] = lerp(bubble.corners.bottomLeft, viewer.corners.bottomLeft, within)
        if (bubble.relativeCorners) {
            // A spring far past the bubble can turn the rectangle inside out: nothing of it shows.
            val most = (min(visible.width, visible.height) / 2f).coerceAtLeast(0f)
            for (corner in corners.indices) corners[corner] = corners[corner].coerceIn(0f, 1f) * most
        }
    }

    private fun MutableRect.setLerp(
        from: Rect,
        to: Rect,
        fraction: Float,
    ) = set(
        lerp(from.left, to.left, fraction),
        lerp(from.top, to.top, fraction),
        lerp(from.right, to.right, fraction),
        lerp(from.bottom, to.bottom, fraction),
    )
}

/** A rectangle's corners, and where each one's radius is in a frame's [MediaFlightFrame.corners]. */
internal const val MEDIA_FLIGHT_CORNERS = 4
internal const val TOP_LEFT = 0
internal const val TOP_RIGHT = 1
internal const val BOTTOM_RIGHT = 2
internal const val BOTTOM_LEFT = 3
