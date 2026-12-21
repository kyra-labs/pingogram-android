package dev.kyralabs.pingogram.core.data.attachment

import android.graphics.Rect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoMatrix
import dev.kyralabs.pingogram.core.domain.photoedit.PixelSize
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * How a [PhotoEdit] is applied to a photo stored at [stored] pixels (`docs/adr/0054-photo-editor.md` §2): only
 * [region], the stored pixels under the crop, is decoded, at 1/[sampleSize], and drawn through [toOutput] into an
 * [output]-sized picture; the strokes go through [strokeMatrix]. A photo's EXIF orientation is applied on the way.
 */
internal class PhotoEditPlan(
    val stored: PixelSize,
    val output: PixelSize,
    val toOutput: PhotoMatrix,
    val strokeMatrix: PhotoMatrix,
    val region: Rect,
    val sampleSize: Int,
)

/** The plan for [edit] on a photo stored as [info] says, its output's longer side at most [maxSide]. */
internal fun photoEditPlan(
    info: ImageInfo,
    edit: PhotoEdit,
    maxSide: Int,
): PhotoEditPlan {
    val stored = PixelSize(info.width, info.height)
    val toUpright = uprightMatrix(info.orientation, stored)
    val upright = if (info.orientation.swapsSides) PixelSize(info.height, info.width) else stored
    val output = edit.outputSize(upright, maxSide)
    val region = storedRegion(edit, upright, toUpright.inverted(), stored)
    return PhotoEditPlan(
        stored = stored,
        output = output,
        toOutput = edit.matrix(upright, maxSide).after(toUpright),
        strokeMatrix = edit.strokeMatrix(upright, maxSide),
        region = region,
        sampleSize = sampleSize(region, output),
    )
}

/** From the stored image's pixels to the upright ones: mirrored, then turned clockwise as [orientation] says. */
internal fun uprightMatrix(
    orientation: Orientation,
    stored: PixelSize,
): PhotoMatrix =
    PhotoEdit(quarterTurns = (FULL_TURN - orientation.rotation) % FULL_TURN / QUARTER, flipped = orientation.mirrored)
        .matrix(stored, Int.MAX_VALUE)

/** The stored pixels under [edit]'s crop of the [upright] picture, through [toStored], rounded outwards. */
internal fun storedRegion(
    edit: PhotoEdit,
    upright: PixelSize,
    toStored: PhotoMatrix,
    stored: PixelSize,
): Rect {
    val crop = edit.crop
    val (x1, y1) = crop.left * upright.width to crop.top * upright.height
    val (x2, y2) = crop.right * upright.width to crop.bottom * upright.height
    val xs = floatArrayOf(toStored.mapX(x1, y1), toStored.mapX(x2, y2))
    val ys = floatArrayOf(toStored.mapY(x1, y1), toStored.mapY(x2, y2))
    val left = floor(xs.min()).toInt().coerceIn(0, stored.width - 1)
    val top = floor(ys.min()).toInt().coerceIn(0, stored.height - 1)
    val right = ceil(xs.max()).toInt().coerceIn(left + 1, stored.width)
    return Rect(left, top, right, ceil(ys.max()).toInt().coerceIn(top + 1, stored.height))
}

/** The largest power of two that decodes [region] at least as large as the [output]. */
internal fun sampleSize(
    region: Rect,
    output: PixelSize,
): Int {
    val regionLonger = max(region.width(), region.height())
    val outputLonger = max(output.width, output.height)
    var sampleSize = 1
    while (regionLonger / (sampleSize * 2) >= outputLonger) sampleSize *= 2
    return sampleSize
}

/**
 * The stored rows from [top] to [bottom] cut into bands, each as top and bottom (exclusive), each at most [maxPixels]
 * once [width] stored pixels across are decoded at [sampleSize]; at least one decoded row each.
 */
internal fun bandRows(
    top: Int,
    bottom: Int,
    width: Int,
    sampleSize: Int,
    maxPixels: Int,
): List<Pair<Int, Int>> {
    val decodedWidth = max(1, (width + sampleSize - 1) / sampleSize)
    val rows = max(1, maxPixels / decodedWidth) * sampleSize
    return (top until bottom step rows).map { it to min(bottom, it + rows) }
}

private const val FULL_TURN = 360
private const val QUARTER = 90
