package dev.kyralabs.pingogram.benchmark

import android.media.Image
import java.nio.ByteBuffer

/**
 * The CPU fallback as production code would write it, for [VideoStickerFramesProbe]: each plane of a frame read once
 * in bulk from the decoder's buffers ([copy]), which may be device memory that is slow to read byte by byte, into
 * arrays kept from frame to frame; then the same BT.601 conversion as [toArgb] from those arrays ([toArgb]), with the
 * chroma of each pair of pixels worked out once and the chroma offsets of each column computed in advance.
 */
internal class CopiedPlanes(
    private val size: Int,
) {
    private val pairs = size shr 1
    private val y = Plane()
    private val u = Plane()
    private val v = Plane()
    private val alpha = Plane()

    /** Reads the planes of [colour] (YUV 4:2:0) and the luma of [mask], the alpha stream's frame. */
    fun copy(
        colour: Image,
        mask: Image,
    ) {
        val (yPlane, uPlane, vPlane) = colour.planes
        y.read(yPlane)
        u.read(uPlane)
        v.read(vPlane)
        alpha.read(mask.planes[0])
    }

    /** The frame last [copy]ed, as ARGB pixels in [out]. */
    fun toArgb(out: IntArray) {
        for (row in 0 until size) {
            val yRow = row * y.rowStride
            val uRow = (row shr 1) * u.rowStride
            val vRow = (row shr 1) * v.rowStride
            val aRow = row * alpha.rowStride
            val outRow = row * size
            for (pair in 0 until pairs) {
                val cb = (u.bytes[uRow + u.columns[pair]].toInt() and BYTE) - CHROMA_OFFSET
                val cr = (v.bytes[vRow + v.columns[pair]].toInt() and BYTE) - CHROMA_OFFSET
                val red = CR_TO_RED * cr
                val green = -CB_TO_GREEN * cb - CR_TO_GREEN * cr
                val blue = CB_TO_BLUE * cb
                val column = pair shl 1
                out[outRow + column] = pixel(yRow + column, aRow + column, red, green, blue)
                out[outRow + column + 1] = pixel(yRow + column + 1, aRow + column + 1, red, green, blue)
            }
        }
    }

    private fun pixel(
        yIndex: Int,
        aIndex: Int,
        red: Int,
        green: Int,
        blue: Int,
    ): Int {
        val luma = LUMA_SCALE * ((y.bytes[yIndex].toInt() and BYTE) - LUMA_OFFSET)
        val opacity = alpha.bytes[aIndex].toInt() and BYTE
        return (opacity shl ALPHA_SHIFT) or
            (channel(luma + red) shl RED_SHIFT) or
            (channel(luma + green) shl GREEN_SHIFT) or
            channel(luma + blue)
    }

    /** One plane's bytes, kept between frames, and where each pair of columns' sample is in a row. */
    private inner class Plane {
        var bytes = ByteArray(0)
            private set
        var rowStride = 0
            private set
        val columns = IntArray(pairs)
        private var pixelStride = -1

        fun read(plane: Image.Plane) {
            val buffer: ByteBuffer = plane.buffer
            buffer.rewind()
            val length = buffer.remaining()
            if (bytes.size < length) bytes = ByteArray(length)
            buffer.get(bytes, 0, length)
            rowStride = plane.rowStride
            if (plane.pixelStride != pixelStride) {
                pixelStride = plane.pixelStride
                for (pair in columns.indices) columns[pair] = pair * pixelStride
            }
        }
    }
}
