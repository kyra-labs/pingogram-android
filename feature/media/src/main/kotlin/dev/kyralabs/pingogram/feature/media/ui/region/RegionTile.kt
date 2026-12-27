package dev.kyralabs.pingogram.feature.media.ui.region

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize

/**
 * One square of a picture decoded from its file while zoomed in: square [column], [row] of the grid that divides the
 * picture, read at every [sample]-th pixel, into squares of [TILE_SIDE] decoded pixels. The squares at the picture's
 * right and bottom edges are cut off there.
 */
internal data class RegionTile(
    val sample: Int,
    val column: Int,
    val row: Int,
) {
    /** The part of a picture of [picture] pixels this square holds, in the picture's own pixels. */
    fun rect(picture: IntSize): IntRect {
        val side = TILE_SIDE * sample
        return IntRect(
            left = column * side,
            top = row * side,
            right = minOf((column + 1) * side, picture.width),
            bottom = minOf((row + 1) * side, picture.height),
        )
    }

    /** The memory this square of [picture] takes decoded at [bytesPerPixel]: what it holds, not a full square. */
    fun bytes(
        picture: IntSize,
        bytesPerPixel: Int,
    ): Long {
        val rect = rect(picture)
        return decoded(rect.width, sample).toLong() * decoded(rect.height, sample) * bytesPerPixel
    }
}

/** How many pixels [pixels] of a picture give read at every [sample]-th: rounded up, as the decoder does. */
internal fun decoded(
    pixels: Int,
    sample: Int,
): Int = (pixels + sample - 1) / sample

/** The side of a square in decoded pixels. */
internal const val TILE_SIDE = 512

/** The memory the decoded regions of one zoomed picture may take: 32 MB. */
internal const val REGION_BUDGET = 32L shl 20

/** The same on a low-RAM phone, where opaque pictures are decoded at two bytes a pixel: 12 MB. */
internal const val LOW_RAM_REGION_BUDGET = 12L shl 20

/** The bytes a decoded pixel takes in Android's usual format, and in `RGB_565`. */
internal const val FULL_PIXEL_BYTES = 4
internal const val LOW_RAM_PIXEL_BYTES = 2
