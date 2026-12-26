package dev.kyralabs.pingogram.feature.media.ui.region

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.MIN_SCALE
import dev.kyralabs.pingogram.feature.media.ui.zoom.Zoom
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.visiblePart
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.roundToInt

// Which squares of a zoomed picture to decode from its file, pure so it is unit-tested.

/**
 * The squares of a picture of [picture] pixels that show at [zoom] in [bounds], nearest the middle of the page first,
 * read at the sharpness the zoom shows (about one decoded pixel a screen pixel, never more than the file has), coarser
 * only while what is in view would take more than [budget]. None while the picture is fitted, and none where the
 * copy decoded for the page at rest, [atRest] pixels of it, is as sharp already.
 */
internal fun planRegions(
    picture: IntSize,
    atRest: IntSize,
    bounds: ZoomBounds,
    zoom: Zoom,
    budget: RegionBudget,
): List<RegionTile> {
    val content = bounds.content
    val known = picture.width > 0 && picture.height > 0 && content.width > 0f && content.height > 0f
    if (!known || zoom.scale <= MIN_SCALE) return emptyList()
    // Screen pixels one of the picture's own pixels takes at this zoom.
    val shown = content.width * zoom.scale / picture.width
    var sample = sampleFor(shown)
    var tiles = tilesInView(picture, bounds, zoom, sample)
    while (tiles.sumOf { it.bytes(picture, budget.bytesPerPixel) } > budget.bytes && sample < MAX_SAMPLE) {
        sample *= 2
        tiles = tilesInView(picture, bounds, zoom, sample)
    }
    val sharperThanRest = picture.width.toFloat() / sample > atRest.width
    return if (sharperThanRest) tiles else emptyList()
}

/**
 * Every how many pixels a picture is read when one of its pixels shows [shown] screen pixels wide: the power of two
 * nearest to one decoded pixel a screen pixel, which is what `BitmapRegionDecoder` samples by; every pixel at least.
 */
internal fun sampleFor(shown: Float): Int =
    when {
        shown >= 1f -> 1
        shown * MAX_SAMPLE <= 1f -> MAX_SAMPLE
        else -> (1 shl log2(1f / shown).roundToInt()).coerceAtMost(MAX_SAMPLE)
    }

private fun tilesInView(
    picture: IntSize,
    bounds: ZoomBounds,
    zoom: Zoom,
    sample: Int,
): List<RegionTile> {
    val part = visiblePart(bounds, zoom)
    val side = (TILE_SIDE * sample).toFloat()
    val columns = floor(part.left * picture.width / side).toInt() until ceil(part.right * picture.width / side).toInt()
    val rows = floor(part.top * picture.height / side).toInt() until ceil(part.bottom * picture.height / side).toInt()
    val middle = Offset(part.center.x * picture.width / side, part.center.y * picture.height / side)
    return rows
        .flatMap { row -> columns.map { column -> RegionTile(sample, column, row) } }
        .sortedBy { (Offset(it.column + HALF, it.row + HALF) - middle).getDistanceSquared() }
}

/** As coarse as a picture is ever read: one pixel in 1024. */
private const val MAX_SAMPLE = 1024

/** A square's middle, in squares. */
private const val HALF = 0.5f
