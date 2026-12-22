package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoMatrix
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.PixelSize
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where [edit]'s lines go on the canvas (`docs/adr/0054-photo-editor.md` §1, §6), for a photo [aspect] times wider
 * than tall. A line's points are fractions of the upright photo, its width a fraction of the cropped picture's shorter
 * side; on the canvas, the whole photo turned and flipped fills `place` (`CropGeometry.photo`). The mapping is
 * `PhotoEdit.strokeMatrix` with no crop, so the screen and `core:data` put a line on the same pixels.
 */
internal class StrokeSpace(
    edit: PhotoEdit,
    aspect: Float,
) {
    private val source = PixelSize((SIDE * aspect).roundToInt().coerceAtLeast(1), SIDE)
    private val whole = edit.copy(crop = CropRect.FULL)
    private val wholeSize = whole.outputSize(source, Int.MAX_VALUE)
    private val toWhole: PhotoMatrix = whole.strokeMatrix(source, Int.MAX_VALUE)
    private val fromWhole: PhotoMatrix = toWhole.inverted()

    /** The cropped picture's shorter side, in the whole photo's pixels: what a line's width is a fraction of. */
    private val cropSide = min(edit.crop.width * source.width, edit.crop.height * source.height)

    /** The fractions [x], [y] of the photo where [place] shows them. */
    fun toCanvas(
        place: Rect,
        x: Float,
        y: Float,
    ): Offset {
        val scale = scale(place)
        return Offset(place.left + toWhole.mapX(x, y) * scale, place.top + toWhole.mapY(x, y) * scale)
    }

    /** The fractions of the photo at [point] on the canvas, the photo shown in [place]. */
    fun toPhoto(
        place: Rect,
        point: Offset,
    ): Offset {
        val scale = scale(place)
        val x = (point.x - place.left) / scale
        val y = (point.y - place.top) / scale
        return Offset(fromWhole.mapX(x, y), fromWhole.mapY(x, y))
    }

    /** A line [width] wide (a fraction, as a [PhotoStroke] keeps it) in the canvas's pixels, the photo in [place]. */
    fun widthOnCanvas(
        place: Rect,
        width: Float,
    ): Float = width * cropSide * scale(place)

    /** [pixels] on the canvas as a line's width, a fraction of the cropped picture's shorter side. */
    fun widthOfPixels(
        place: Rect,
        pixels: Float,
    ): Float = pixels / (cropSide * scale(place))

    /** [stroke] as a path on the canvas: a dot is a line of no length, drawn with its round caps. */
    fun path(
        place: Rect,
        stroke: PhotoStroke,
    ): Path =
        Path().apply {
            val p = stroke.points
            val start = toCanvas(place, p[0], p[1])
            moveTo(start.x, start.y)
            if (stroke.pointCount == 1) lineTo(start.x, start.y)
            for (i in 1 until stroke.pointCount) {
                val next = toCanvas(place, p[2 * i], p[2 * i + 1])
                lineTo(next.x, next.y)
            }
        }

    /**
     * The indices of [strokes] that a finger moving from [from] to [to], [reach] pixels around it, meets on the canvas:
     * its whole way, so a fast flick does not jump over a thin line.
     */
    fun touched(
        place: Rect,
        strokes: List<PhotoStroke>,
        from: Offset,
        to: Offset,
        reach: Float,
    ): Set<Int> =
        strokes.indices
            .filter { index ->
                val stroke = strokes[index]
                distance(place, stroke, from, to) <= reach + widthOnCanvas(place, stroke.width) / 2f
            }.toSet()

    private fun scale(place: Rect): Float = place.width / wholeSize.width

    /** How far the segment [from]–[to] comes to [stroke]'s nearest segment, on the canvas. */
    private fun distance(
        place: Rect,
        stroke: PhotoStroke,
        from: Offset,
        to: Offset,
    ): Float {
        val p = stroke.points
        var previous = toCanvas(place, p[0], p[1])
        var nearest = segmentDistance(previous, from, to)
        for (i in 1 until stroke.pointCount) {
            val next = toCanvas(place, p[2 * i], p[2 * i + 1])
            nearest = min(nearest, segmentsDistance(from, to, previous, next))
            previous = next
        }
        return nearest
    }

    private companion object {
        /** The photo's height in the space's own pixels: only ratios matter, and this keeps rounding small. */
        const val SIDE = 4096
    }
}

/** How far the segments [a]–[b] and [c]–[d] come to each other: 0 where they cross. */
private fun segmentsDistance(
    a: Offset,
    b: Offset,
    c: Offset,
    d: Offset,
): Float {
    val crosses = side(a, b, c) * side(a, b, d) < 0f && side(c, d, a) * side(c, d, b) < 0f
    return if (crosses) {
        0f
    } else {
        minOf(segmentDistance(a, c, d), segmentDistance(b, c, d), segmentDistance(c, a, b), segmentDistance(d, a, b))
    }
}

/** Which side of the line through [a] and [b] [point] is on: the sign of their cross product. */
private fun side(
    a: Offset,
    b: Offset,
    point: Offset,
): Float = (b.x - a.x) * (point.y - a.y) - (b.y - a.y) * (point.x - a.x)

/** How far [point] is from the segment [a]–[b]. */
private fun segmentDistance(
    point: Offset,
    a: Offset,
    b: Offset,
): Float {
    val along = b - a
    val length = along.x * along.x + along.y * along.y
    if (length == 0f) return (point - a).getDistance()
    val t = (((point.x - a.x) * along.x + (point.y - a.y) * along.y) / length).coerceIn(0f, 1f)
    return hypot(point.x - (a.x + t * along.x), point.y - (a.y + t * along.y))
}
