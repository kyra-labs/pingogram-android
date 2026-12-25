package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.ui.geometry.Offset
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The crop frame as the editor shows it (`docs/adr/0054-photo-editor.md` §5): fractions of the photo as the edit turns
 * and flips it, where the frame's handles, ratios and screen reader actions work, and back to the crop of the source a
 * [PhotoEdit] keeps. A photo shown `aspect` times wider than tall; every frame stays on it, at least [MIN_SIDE] of its
 * shorter side, and no wider or taller than [MAX_RATIO] : 1, past which a photo goes as a file.
 */
internal object CropFrame {
    /** The smallest side of a frame, as a fraction of the photo's shorter side. */
    const val MIN_SIDE = 0.1f

    /** The widest frame, and the tallest: 20 : 1. */
    const val MAX_RATIO = 20f

    /** How far a screen reader's "Move" action moves the frame: 5% of the photo. */
    const val MOVE_STEP = 0.05f

    /** How much a screen reader's "Larger" grows the frame, and "Smaller" shrinks it. */
    const val SCALE_STEP = 1.1f

    /** [edit]'s crop as fractions of the photo as it shows it, turned and flipped. */
    fun shown(edit: PhotoEdit): CropRect {
        var box = edit.crop.let { Box(it.left, it.top, it.right, it.bottom) }
        if (edit.flipped) box = Box(1f - box.right, box.top, 1f - box.left, box.bottom)
        // A counter-clockwise turn takes (x, y) to (y, 1 - x).
        repeat(edit.quarterTurns) { box = Box(box.top, 1f - box.right, box.bottom, 1f - box.left) }
        return box.toCrop(1f)
    }

    /** [edit] cropped to [shown], fractions of the photo as [edit] shows it. */
    fun showing(
        edit: PhotoEdit,
        shown: CropRect,
    ): PhotoEdit {
        var box = Box(shown.left, shown.top, shown.right, shown.bottom)
        // Undoing a counter-clockwise turn takes (x, y) to (1 - y, x).
        repeat(edit.quarterTurns) { box = Box(1f - box.bottom, box.left, 1f - box.top, box.right) }
        if (edit.flipped) box = Box(1f - box.right, box.top, 1f - box.left, box.bottom)
        return edit.copy(crop = box.toCrop(1f))
    }

    /** How many times wider than tall [edit] shows a photo [sourceAspect] times wider than tall. */
    fun shownAspect(
        sourceAspect: Float,
        edit: PhotoEdit,
    ): Float = if (edit.quarterTurns % 2 == 1) 1f / sourceAspect else sourceAspect

    /**
     * [frame] with [handle] dragged by [drag], fractions of the photo's width and height. Without a [ratio] the sides
     * it names move; with one, a corner keeps the ratio about the opposite corner, and the edges stay.
     */
    fun resized(
        frame: CropRect,
        handle: CropHandle,
        drag: Offset,
        aspect: Float,
        ratio: Float?,
    ): CropRect {
        val box = Box.of(frame, aspect)
        val dx = drag.x * aspect
        val resized =
            when {
                ratio == null -> freeResize(box, handle, dx, drag.y, aspect)
                handle.isCorner -> lockedResize(box, handle, Offset(dx, drag.y), aspect, ratio)
                else -> box
            }
        return resized.toCrop(aspect)
    }

    /** [frame] moved by [dx], [dy] (fractions of the photo), no further than the photo's edges. */
    fun moved(
        frame: CropRect,
        dx: Float,
        dy: Float,
    ): CropRect {
        val x = clamp(dx, -frame.left, 1f - frame.right)
        val y = clamp(dy, -frame.top, 1f - frame.bottom)
        return cropWithin(frame.left + x, frame.top + y, frame.right + x, frame.bottom + y)
    }

    /**
     * The largest frame of [ratio] on the photo, centred where [frame] is as far as the photo allows; [frame] itself
     * without a ratio.
     */
    fun fitted(
        frame: CropRect,
        aspect: Float,
        ratio: Float?,
    ): CropRect {
        if (ratio == null) return frame
        val width = min(aspect, ratio)
        return centred(Box.of(frame, aspect), width, width / ratio, aspect).toCrop(aspect)
    }

    /** [frame] grown [factor] times about its centre, its ratio kept, no larger than the photo nor below the least. */
    fun scaled(
        frame: CropRect,
        factor: Float,
        aspect: Float,
    ): CropRect {
        val box = Box.of(frame, aspect)
        val least = MIN_SIDE * min(aspect, 1f)
        val scale = clamp(factor, least / min(box.width, box.height), min(aspect / box.width, 1f / box.height))
        return centred(box, box.width * scale, box.height * scale, aspect).toCrop(aspect)
    }

    private fun freeResize(
        box: Box,
        handle: CropHandle,
        dx: Float,
        dy: Float,
        aspect: Float,
    ): Box {
        val least = MIN_SIDE * min(aspect, 1f)
        var top = box.top
        var bottom = box.bottom
        if (handle.top) top = clamp(top + dy, 0f, bottom - least)
        if (handle.bottom) bottom = clamp(bottom + dy, top + least, 1f)
        var left = box.left
        var right = box.right
        if (handle.left || handle.right) {
            val height = bottom - top
            val narrowest = max(least, height / MAX_RATIO)
            if (handle.left) left = clamp(left + dx, max(0f, right - height * MAX_RATIO), right - narrowest)
            if (handle.right) right = clamp(right + dx, left + narrowest, min(aspect, left + height * MAX_RATIO))
        } else {
            val width = right - left
            val lowest = max(least, width / MAX_RATIO)
            if (handle.top) top = clamp(top, bottom - width * MAX_RATIO, bottom - lowest)
            if (handle.bottom) bottom = clamp(bottom, top + lowest, top + width * MAX_RATIO)
        }
        return Box(left, top, right, bottom)
    }

    /** A corner dragged with the ratio kept: the frame's width follows the side the finger moved the most. */
    private fun lockedResize(
        box: Box,
        handle: CropHandle,
        drag: Offset,
        aspect: Float,
        ratio: Float,
    ): Box {
        val anchorX = if (handle.left) box.right else box.left
        val anchorY = if (handle.top) box.bottom else box.top
        val alongX = if (handle.left) anchorX - (box.left + drag.x) else box.right + drag.x - anchorX
        val alongY = (if (handle.top) anchorY - (box.top + drag.y) else box.bottom + drag.y - anchorY) * ratio
        val wanted = if (abs(alongX - box.width) >= abs(alongY - box.width)) alongX else alongY
        val roomX = if (handle.left) anchorX else aspect - anchorX
        val roomY = if (handle.top) anchorY else 1f - anchorY
        val least = MIN_SIDE * min(aspect, 1f)
        val width = clamp(wanted, max(least, least * ratio), min(roomX, roomY * ratio))
        val height = width / ratio
        val left = if (handle.left) anchorX - width else anchorX
        val top = if (handle.top) anchorY - height else anchorY
        return Box(left, top, left + width, top + height)
    }

    /** A frame [width] by [height] centred on [box]'s centre, moved in as far as the photo needs. */
    private fun centred(
        box: Box,
        width: Float,
        height: Float,
        aspect: Float,
    ): Box {
        val left = clamp((box.left + box.right - width) / 2f, 0f, aspect - width)
        val top = clamp((box.top + box.bottom - height) / 2f, 0f, 1f - height)
        return Box(left, top, left + width, top + height)
    }

    /** A frame on a photo `aspect` wide and 1 tall, where a ratio is a frame's width over its height. */
    private class Box(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top

        fun toCrop(aspect: Float): CropRect = cropWithin(left / aspect, top, right / aspect, bottom)

        companion object {
            fun of(
                frame: CropRect,
                aspect: Float,
            ) = Box(frame.left * aspect, frame.top, frame.right * aspect, frame.bottom)
        }
    }
}

/** [value] at least [low] and at most [high]; [high] wins when they cross, the photo's edge over the least size. */
private fun clamp(
    value: Float,
    low: Float,
    high: Float,
): Float = value.coerceAtLeast(low).coerceAtMost(high)

/**
 * The crop between these sides, fractions of the photo, each kept on it first: rounding can put one just past an edge,
 * which a [CropRect] refuses.
 */
private fun cropWithin(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
): CropRect = CropRect(left.coerceAtLeast(0f), top.coerceAtLeast(0f), right.coerceAtMost(1f), bottom.coerceAtMost(1f))
