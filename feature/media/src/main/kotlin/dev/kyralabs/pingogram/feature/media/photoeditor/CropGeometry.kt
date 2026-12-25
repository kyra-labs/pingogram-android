package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import kotlin.math.abs
import kotlin.math.min

/**
 * Where the editor's canvas puts the photo, shown `aspect` times wider than tall: while cropping, all of it fitted
 * inside a margin (room for the handles' touch targets), zoomed and panned; while drawing, its crop fitted. Between
 * the two, `cropping` going from 0 to 1, it moves from one to the other. Pure, so the frame's handles and the drawing
 * read one tested layout.
 */
internal object CropGeometry {
    /** How far the photo zooms in. */
    const val ZOOM_MAX = 4f

    /**
     * The whole photo on the canvas, fitted as [fitting] says, zoomed [zoom] times about the canvas's centre and
     * moved by [pan], while [cropping] is 1; placed so that [crop] (fractions of it as shown) fills the fitted space
     * while it is 0.
     */
    fun photo(
        fitting: Fitting,
        aspect: Float,
        crop: Rect,
        view: Viewport,
        cropping: Float,
    ): Rect {
        val whole = fitting.fit(aspect)
        val zoomed = centred(whole.center + view.pan, whole.size * view.zoom)
        if (cropping >= 1f) return zoomed
        val shown = fitting.fit(crop.width * aspect / crop.height)
        val width = shown.width / crop.width
        val height = shown.height / crop.height
        val cropped = Rect(Offset(shown.left - crop.left * width, shown.top - crop.top * height), Size(width, height))
        return lerp(cropped, zoomed, cropping)
    }

    /** [frame], fractions of the photo as shown, where [photo] puts it. */
    fun frame(
        photo: Rect,
        frame: Rect,
    ): Rect =
        Rect(
            photo.left + frame.left * photo.width,
            photo.top + frame.top * photo.height,
            photo.left + frame.right * photo.width,
            photo.top + frame.bottom * photo.height,
        )

    /** How far [delta] moves on [photo], as fractions of its width and height. */
    fun fractions(
        photo: Rect,
        delta: Offset,
    ): Offset = Offset(delta.x / photo.width, delta.y / photo.height)

    /**
     * The handle of [frame] within [reach] of [point]: a corner before an edge, and no edge while [cornersOnly] (a
     * fixed ratio); null when none is, inside the frame or out of it.
     */
    fun handleAt(
        frame: Rect,
        point: Offset,
        reach: Float,
        cornersOnly: Boolean,
    ): CropHandle? {
        val nearLeft = abs(point.x - frame.left) <= reach
        val nearRight = !nearLeft && abs(point.x - frame.right) <= reach
        val nearTop = abs(point.y - frame.top) <= reach
        val nearBottom = !nearTop && abs(point.y - frame.bottom) <= reach
        val alongX = point.x in frame.left..frame.right
        val alongY = point.y in frame.top..frame.bottom
        return CropHandle.entries.firstOrNull { handle ->
            (handle.isCorner || !cornersOnly) &&
                side(handle.left, handle.right, nearLeft, nearRight, alongX) &&
                side(handle.top, handle.bottom, nearTop, nearBottom, alongY)
        }
    }

    /**
     * Whether a handle moving the [start] or [end] side, or neither, is in reach along one axis: one moving neither
     * (an edge's) only away from both ends, so a finger in a corner takes the corner.
     */
    private fun side(
        start: Boolean,
        end: Boolean,
        nearStart: Boolean,
        nearEnd: Boolean,
        along: Boolean,
    ): Boolean =
        when {
            start -> nearStart
            end -> nearEnd
            else -> along && !nearStart && !nearEnd
        }

    /** [this] as a rectangle of fractions, for drawing and animating. */
    fun CropRect.toRect(): Rect = Rect(left, top, right, bottom)

    /**
     * [this], the frame as drawn on a photo [aspect] times wider than tall, as a crop: on the photo and no smaller than
     * the least frame, as the spring that moves it swings past both, and its sides past each other.
     */
    fun Rect.toCrop(aspect: Float): CropRect {
        val height = CropFrame.MIN_SIDE * min(aspect, 1f)
        val width = height / aspect
        val left = left.coerceIn(0f, 1f - width)
        val top = top.coerceIn(0f, 1f - height)
        return CropRect(
            left,
            top,
            right.coerceAtLeast(left + width).coerceAtMost(1f),
            bottom.coerceAtLeast(top + height).coerceAtMost(1f),
        )
    }

    /** A rectangle of [size] centred on [center]. */
    fun centred(
        center: Offset,
        size: Size,
    ) = Rect(Offset(center.x - size.width / 2f, center.y - size.height / 2f), size)
}

/** A canvas of [size], where the photo fits within [margin] all around. */
internal data class Fitting(
    val size: Size,
    val margin: Float,
) {
    /** The largest rectangle [aspect] times wider than tall within the margin, centred. */
    fun fit(aspect: Float): Rect {
        val height = min((size.width - 2 * margin) / aspect, size.height - 2 * margin).coerceAtLeast(0f)
        return CropGeometry.centred(Offset(size.width / 2f, size.height / 2f), Size(height * aspect, height))
    }
}

/**
 * How the photo is zoomed in while cropping, [zoom] times, and moved by [pan] pixels from the canvas's centre. [zoomed]
 * keeps it between 1 and [CropGeometry.ZOOM_MAX], moved no further than its own edges.
 */
internal data class Viewport(
    val zoom: Float = 1f,
    val pan: Offset = Offset.Zero,
) {
    /** [this] zoomed by [factor] and moved by [move], on a photo that fits [fitted] unzoomed. */
    fun zoomed(
        factor: Float,
        move: Offset,
        fitted: Size,
    ): Viewport {
        val next = (zoom * factor).coerceIn(1f, CropGeometry.ZOOM_MAX)
        val roomX = (next - 1f) * fitted.width / 2f
        val roomY = (next - 1f) * fitted.height / 2f
        val moved = pan * (next / zoom) + move
        return Viewport(next, Offset(moved.x.coerceIn(-roomX, roomX), moved.y.coerceIn(-roomY, roomY)))
    }
}
