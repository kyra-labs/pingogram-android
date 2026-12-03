package dev.kyralabs.pingogram.core.ui.sticker

import java.nio.ByteBuffer

/**
 * One decoded frame of a video sticker, [width] × [height], turned into ARGB pixels on the CPU
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`): each plane is first copied in bulk from the decoder's
 * buffers into arrays kept from frame to frame ([colour], [alpha]), as reading those buffers pixel by pixel is several
 * times slower, then converted from the arrays ([toArgb]): YUV 4:2:0, BT.601 limited range, in fixed point, with the
 * alpha stream's luma as each pixel's alpha. Used by one thread at a time.
 */
internal class VideoFramePixels(
    private val width: Int,
    private val height: Int,
) {
    private val chromaWidth = (width + 1) shr 1
    private val y = Plane()
    private val u = Plane()
    private val v = Plane()
    private val alphaPlane = Plane()
    private var opaque = true

    /** Copies the colour frame's planes: luma, then the two chroma planes, each with its row and pixel strides. */
    fun colour(
        luma: PlaneBuffer,
        cb: PlaneBuffer,
        cr: PlaneBuffer,
    ) {
        y.read(luma, samples = 0)
        u.read(cb, chromaWidth)
        v.read(cr, chromaWidth)
    }

    /** Copies the alpha stream's luma, or forgets it ([plane] null): the frame is then opaque. */
    fun alpha(plane: PlaneBuffer?) {
        opaque = plane == null
        plane?.let { alphaPlane.read(it, samples = 0) }
    }

    /**
     * The frame last copied, as non-premultiplied ARGB pixels, row after row, in [out]. Each pair of columns shares its
     * chroma, worked out once: the loop measured on a phone for the ADR. Luma and alpha samples are one byte apart, as
     * the platform's YUV 4:2:0 output always lays out its luma.
     */
    fun toArgb(out: IntArray) {
        for (row in 0 until height) {
            val chromaRow = row shr 1
            val uRow = chromaRow * u.rowStride
            val vRow = chromaRow * v.rowStride
            val yRow = row * y.rowStride
            val aRow = row * alphaPlane.rowStride
            val outRow = row * width
            for (pair in 0 until chromaWidth) {
                val cb = (u.bytes[uRow + u.columns[pair]].toInt() and BYTE) - CHROMA_OFFSET
                val cr = (v.bytes[vRow + v.columns[pair]].toInt() and BYTE) - CHROMA_OFFSET
                val red = CR_TO_RED * cr
                val green = -CB_TO_GREEN * cb - CR_TO_GREEN * cr
                val blue = CB_TO_BLUE * cb
                val column = pair shl 1
                out[outRow + column] = pixel(yRow + column, aRow + column, red, green, blue)
                // An odd width's last pair has one column.
                if (column + 1 < width) {
                    out[outRow + column + 1] = pixel(yRow + column + 1, aRow + column + 1, red, green, blue)
                }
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
        val opacity = if (opaque) BYTE else alphaPlane.bytes[aIndex].toInt() and BYTE
        return (opacity shl ALPHA_SHIFT) or
            (channel(luma + red) shl RED_SHIFT) or
            (channel(luma + green) shl GREEN_SHIFT) or
            channel(luma + blue)
    }

    /** One plane's bytes, kept between frames, and where each sample of a row is in it ([columns], for chroma). */
    private class Plane {
        var bytes = ByteArray(0)
            private set
        var rowStride = 0
            private set
        var columns = IntArray(0)
            private set
        private var pixelStride = -1

        fun read(
            plane: PlaneBuffer,
            samples: Int,
        ) {
            // The decoder's buffer, handed back once the frame is copied: read from its start, without a copy of it.
            val buffer = plane.buffer
            buffer.rewind()
            val length = buffer.remaining()
            if (bytes.size < length) bytes = ByteArray(length)
            buffer.get(bytes, 0, length)
            rowStride = plane.rowStride
            if (plane.pixelStride != pixelStride || columns.size != samples) {
                pixelStride = plane.pixelStride
                columns = IntArray(samples) { it * pixelStride }
            }
        }
    }

    /** A plane as the decoder hands it over: its bytes, and the bytes from one row, or one sample, to the next. */
    class PlaneBuffer(
        val buffer: ByteBuffer,
        val rowStride: Int,
        val pixelStride: Int,
    )

    private companion object {
        // BT.601 limited range in 8.8 fixed point: 1.164, 1.596, 0.391, 0.813, 2.018.
        const val LUMA_SCALE = 298
        const val CR_TO_RED = 409
        const val CB_TO_GREEN = 100
        const val CR_TO_GREEN = 208
        const val CB_TO_BLUE = 516
        const val LUMA_OFFSET = 16
        const val CHROMA_OFFSET = 128
        const val FIXED_SHIFT = 8
        const val FIXED_HALF = 128
        const val BYTE = 0xFF
        const val ALPHA_SHIFT = 24
        const val RED_SHIFT = 16
        const val GREEN_SHIFT = 8

        /** A fixed-point sum as one 0–255 channel. */
        fun channel(fixed: Int): Int = ((fixed + FIXED_HALF) shr FIXED_SHIFT).coerceIn(0, BYTE)
    }
}
