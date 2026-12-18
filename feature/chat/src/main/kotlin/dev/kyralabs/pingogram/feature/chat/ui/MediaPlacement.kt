package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/**
 * Where a media bubble's media lies, in the bubble's pixels, as its layout last placed it: what
 * [backgroundAroundMedia] paints around. Snapshot state read in the draw phase, so a change redraws the bubble only.
 */
@Stable
internal class MediaPlacement {
    var rect by mutableStateOf(IntRect.Zero)
}

/**
 * The bubble's container in [color] and [shape], painted only around its media ([placement]): above it, below it and
 * beside it, never under it. Media on its way to or from the viewer leaves its place empty, so nothing in the bubble's
 * color shows there, and no pixel the media covers is painted twice. Each part is a rectangle clip, cheap to draw.
 */
internal fun Modifier.backgroundAroundMedia(
    color: Color,
    shape: Shape,
    placement: MediaPlacement,
): Modifier =
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val parts = partsAround(IntSize(size.width.roundToInt(), size.height.roundToInt()), placement.rect)
        onDrawBehind {
            parts.forEach { part ->
                clipRect(part.left.toFloat(), part.top.toFloat(), part.right.toFloat(), part.bottom.toFloat()) {
                    drawOutline(outline, color)
                }
            }
        }
    }

/**
 * The rectangles of a box of [size] that [media] leaves uncovered: the rows above and below it across the box, then
 * the strips at its sides; none where it fills the box, and the whole box before the media is placed.
 */
internal fun partsAround(
    size: IntSize,
    media: IntRect,
): List<IntRect> {
    val top = media.top.coerceIn(0, size.height)
    val bottom = media.bottom.coerceIn(top, size.height)
    val left = media.left.coerceIn(0, size.width)
    val right = media.right.coerceIn(left, size.width)
    return buildList {
        if (top > 0) add(IntRect(0, 0, size.width, top))
        if (bottom < size.height) add(IntRect(0, bottom, size.width, size.height))
        if (bottom > top && left > 0) add(IntRect(0, top, left, bottom))
        if (bottom > top && right < size.width) add(IntRect(right, top, size.width, bottom))
    }
}
