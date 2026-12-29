package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize

/**
 * One read of the file: the squares of [columns] in [rows] at [sample], decoded as a single region and then cut
 * into its squares. A decoder reads a picture's lines from the top down to the region on every call, so the squares
 * of a row, and of the rows right under it, cost far less read together than one by one.
 */
internal data class RegionRead(
    val sample: Int,
    val columns: IntRange,
    val rows: IntRange,
) {
    /** The squares this read gives. */
    val tiles: List<RegionTile>
        get() = rows.flatMap { row -> columns.map { column -> RegionTile(sample, column, row) } }

    /** The part of a picture of [picture] pixels this read covers, in the picture's own pixels. */
    fun rect(picture: IntSize): IntRect {
        val first = RegionTile(sample, columns.first, rows.first).rect(picture)
        val last = RegionTile(sample, columns.last, rows.last).rect(picture)
        return IntRect(first.left, first.top, last.right, last.bottom)
    }
}

/**
 * The next read for [wanted], most wanted first, where [missing] says which are still to decode: the row of the first
 * missing square, as far to both sides as wanted squares are missing without a gap, with the other rows of its group
 * that miss the same squares. The wanted rows are grouped [READ_ROWS] at a time from the topmost one, so a view is
 * read in as few calls as its rows allow whichever square is asked for first, and a view that moved is followed
 * between two reads. Null with nothing missing.
 */
internal fun nextRead(
    wanted: List<RegionTile>,
    missing: (RegionTile) -> Boolean,
): RegionRead? {
    val first = wanted.firstOrNull(missing) ?: return null
    val level = wanted.filter { it.sample == first.sample }
    val open = level.filter(missing).toSet()

    fun open(
        column: Int,
        row: Int,
    ) = RegionTile(first.sample, column, row) in open
    var left = first.column
    while (open(left - 1, first.row)) left--
    var right = first.column
    while (open(right + 1, first.row)) right++

    fun same(row: Int) = (left..right).all { open(it, row) } && !open(left - 1, row) && !open(right + 1, row)
    val topmost = level.minOf { it.row }
    val group = topmost + (first.row - topmost) / READ_ROWS * READ_ROWS
    var top = first.row
    while (top > group && same(top - 1)) top--
    var bottom = first.row
    while (bottom < group + READ_ROWS - 1 && same(bottom + 1)) bottom++
    return RegionRead(first.sample, left..right, top..bottom)
}

/**
 * This decoded [read] of a picture of [picture] pixels cut into its squares; the bitmap itself where the read is one
 * square. The decoder rounds a sampled region's size, so the cuts follow the bitmap's real size.
 */
internal fun Bitmap.cut(
    read: RegionRead,
    picture: IntSize,
): Map<RegionTile, Bitmap> {
    val whole = read.rect(picture)
    val tiles = read.tiles
    if (tiles.size == 1) return mapOf(tiles.single() to this)
    return tiles.associateWith { tile ->
        val part = tile.rect(picture)
        val left = (part.left - whole.left) * width / whole.width
        val top = (part.top - whole.top) * height / whole.height
        val right = ((part.right - whole.left) * width / whole.width).coerceIn(left + 1, width)
        val bottom = ((part.bottom - whole.top) * height / whole.height).coerceIn(top + 1, height)
        Bitmap.createBitmap(this, left, top, right - left, bottom - top)
    }
}

/** How many rows one read takes at most. */
internal const val READ_ROWS = 2
