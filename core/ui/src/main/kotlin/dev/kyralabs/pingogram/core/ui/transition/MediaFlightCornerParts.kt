package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import dev.kyralabs.pingogram.core.ui.theme.MOTION_REST_THRESHOLD_PX
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.round
import android.graphics.Path as AndroidPath

/**
 * How a follower clips a frame's corners without a mask: the renderer clips directly to a rectangle and to a rounded
 * rectangle of one radius, so the visible part is drawn once per [count] parts, each under a whole-pixel rectangle
 * ([clips]) and the visible rectangle rounded by that part's one radius ([radii]). Corners that share a radius along a
 * side share a part: one part for equal corners, two for a grouped bubble's two radii, four at most. Rewritten each
 * frame ([set]), in place: a follower keeps one for as long as it lives, and a frame allocates nothing.
 */
internal class MediaFlightCornerParts {
    /** How many parts the frame takes: 1, 2 or 4. */
    var count = 0
        private set

    /** Each part's rectangle, on whole pixels; together they cover the visible part and do not overlap. */
    val clips = Array(MEDIA_FLIGHT_CORNERS) { MutableRect(0f, 0f, 0f, 0f) }

    /** Each part's radius; 0 where it clips to its rectangle only. */
    val radii = FloatArray(MEDIA_FLIGHT_CORNERS)

    /** The parts for [visible] with [corners] (top left, top right, bottom right, bottom left). */
    fun set(
        visible: MutableRect,
        corners: FloatArray,
    ) {
        val most = min(visible.width, visible.height) / 2f

        fun radius(corner: Int) = corners[corner].coerceAtMost(most).takeIf { it >= MOTION_REST_THRESHOLD_PX } ?: 0f

        val topLeft = radius(TOP_LEFT)
        val topRight = radius(TOP_RIGHT)
        val bottomRight = radius(BOTTOM_RIGHT)
        val bottomLeft = radius(BOTTOM_LEFT)
        val left = floor(visible.left)
        val top = floor(visible.top)
        val right = ceil(visible.right)
        val bottom = ceil(visible.bottom)
        val splitX = round((visible.left + visible.right) / 2f)
        val splitY = round((visible.top + visible.bottom) / 2f)
        val rows = topLeft == topRight && bottomLeft == bottomRight
        val columns = topLeft == bottomLeft && topRight == bottomRight
        count = 0
        when {
            rows && columns -> {
                part(left, top, right, bottom, topLeft)
            }

            rows -> {
                part(left, top, right, splitY, topLeft)
                part(left, splitY, right, bottom, bottomLeft)
            }

            columns -> {
                part(left, top, splitX, bottom, topLeft)
                part(splitX, top, right, bottom, topRight)
            }

            else -> {
                part(left, top, splitX, splitY, topLeft)
                part(splitX, top, right, splitY, topRight)
                part(splitX, splitY, right, bottom, bottomRight)
                part(left, splitY, splitX, bottom, bottomLeft)
            }
        }
    }

    private fun part(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float,
    ) {
        clips[count].set(left, top, right, bottom)
        radii[count] = radius
        count++
    }
}

/** Sets this path to [bounds] rounded by one [radius], which the renderer clips to directly. */
internal fun Path.round(
    bounds: MutableRect,
    radius: Float,
) {
    rewind()
    asAndroidPath().addRoundRect(
        bounds.left,
        bounds.top,
        bounds.right,
        bounds.bottom,
        radius,
        radius,
        AndroidPath.Direction.CW,
    )
}
