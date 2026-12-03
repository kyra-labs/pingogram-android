package dev.kyralabs.pingogram.benchmark

import android.media.Image

/**
 * The CPU fallback [VideoStickerFramesProbe] times: [colour] (YUV 4:2:0, BT.601 limited range) and the luma of
 * [alpha] (a WebM sticker's alpha stream, whose luma is the alpha) into one ARGB pixel each in [out], [size] square.
 * Integer arithmetic, one pass, as production code would do it without a native library.
 */
internal fun toArgb(
    colour: Image,
    alpha: Image,
    out: IntArray,
    size: Int,
) {
    val (yPlane, uPlane, vPlane) = colour.planes
    val aPlane = alpha.planes[0]
    val y = yPlane.buffer
    val u = uPlane.buffer
    val v = vPlane.buffer
    val a = aPlane.buffer
    for (row in 0 until size) {
        val yRow = row * yPlane.rowStride
        val uRow = (row shr 1) * uPlane.rowStride
        val vRow = (row shr 1) * vPlane.rowStride
        val aRow = row * aPlane.rowStride
        for (column in 0 until size) {
            val luma = LUMA_SCALE * ((y.get(yRow + column).toInt() and BYTE) - LUMA_OFFSET)
            val cb = (u.get(uRow + (column shr 1) * uPlane.pixelStride).toInt() and BYTE) - CHROMA_OFFSET
            val cr = (v.get(vRow + (column shr 1) * vPlane.pixelStride).toInt() and BYTE) - CHROMA_OFFSET
            val red = channel(luma + CR_TO_RED * cr)
            val green = channel(luma - CB_TO_GREEN * cb - CR_TO_GREEN * cr)
            val blue = channel(luma + CB_TO_BLUE * cb)
            val opacity = a.get(aRow + column).toInt() and BYTE
            out[row * size + column] =
                (opacity shl ALPHA_SHIFT) or (red shl RED_SHIFT) or (green shl GREEN_SHIFT) or blue
        }
    }
}

/** A fixed-point sum ([FIXED_SHIFT] fraction bits) as one 0–255 channel. */
internal fun channel(fixed: Int): Int = ((fixed + FIXED_HALF) shr FIXED_SHIFT).coerceIn(0, BYTE)

// BT.601 limited range in 8.8 fixed point: 1.164, 1.596, 0.391, 0.813, 2.018.
internal const val LUMA_SCALE = 298
internal const val CR_TO_RED = 409
internal const val CB_TO_GREEN = 100
internal const val CR_TO_GREEN = 208
internal const val CB_TO_BLUE = 516
internal const val LUMA_OFFSET = 16
internal const val CHROMA_OFFSET = 128
internal const val FIXED_SHIFT = 8
internal const val FIXED_HALF = 128
internal const val BYTE = 0xFF
internal const val ALPHA_SHIFT = 24
internal const val RED_SHIFT = 16
internal const val GREEN_SHIFT = 8
