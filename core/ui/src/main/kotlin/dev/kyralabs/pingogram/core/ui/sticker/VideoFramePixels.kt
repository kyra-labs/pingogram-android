package dev.kyralabs.pingogram.core.ui.sticker

import java.nio.ByteBuffer

/**
 * One decoded frame of a video sticker turned into ARGB pixels on the CPU
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`): each plane is first copied in bulk from the decoder's
 * buffers into arrays kept from frame to frame ([colour], [alpha]), as reading those buffers pixel by pixel is several
 * times slower, then converted from the arrays ([toArgb]): YUV 4:2:0, BT.601 limited range, in fixed point, with the
 * alpha stream's luma as each pixel's alpha. The frame's size is the decoder's picture's, never the file's header's, and
 * a frame is converted only once every plane holds each sample it reads ([ready]). Used by one thread at a time.
 */
internal class VideoFramePixels {
    /** The size of the frame last copied, as the decoder gave it. */
    var width = 0
        private set
    var height = 0
        private set

    private var chromaWidth = 0
    private val y = Plane()
    private val u = Plane()
    private val v = Plane()
    private val alphaPlane = Plane()
    private var opaque = true
    private var alphaSize: String? = null
    private var colourCopied = false
    private var alphaCopied = false

    /** Whether the frame last copied can be converted: its colour planes, and its alpha if it has one, fit its size. */
    val ready: Boolean get() = colourCopied && alphaCopied

    /** Copies the colour frame's planes: luma, then the two chroma planes, each with its row and pixel strides. */
    fun colour(picture: Picture) {
        width = picture.width
        height = picture.height
        chromaWidth = (width + 1) shr 1
        val chromaHeight = (height + 1) shr 1
        val planes = picture.planes
        alphaCopied = false
        colourCopied =
            width in 1..MAX_SIDE &&
            height in 1..MAX_SIDE &&
            planes.size >= COLOUR_PLANES &&
            y.read(planes[0], height, width, luma = true) &&
            u.read(planes[1], chromaHeight, chromaWidth, luma = false) &&
            v.read(planes[2], chromaHeight, chromaWidth, luma = false)
    }

    /**
     * Copies the alpha stream's luma, or forgets it ([picture] null): the frame is then opaque. An alpha picture of
     * another size than the colour frame's leaves the frame not [ready], rather than drawn opaque, as a box.
     */
    fun alpha(picture: Picture?) {
        opaque = picture == null
        alphaSize = picture?.let { "${it.width}×${it.height}" }
        alphaCopied =
            picture == null ||
            (
                picture.width == width &&
                    picture.height == height &&
                    picture.planes.isNotEmpty() &&
                    alphaPlane.read(picture.planes[0], height, width, luma = true)
            )
    }

    /**
     * The frame last copied, as non-premultiplied ARGB pixels, row after row, in [out] of at least [width] × [height].
     * Only for a [ready] frame. Each pair of columns shares its chroma, worked out once: the loop measured on a phone for
     * the ADR.
     */
    fun toArgb(out: IntArray) {
        check(ready && out.size >= width * height) { "frame not ready to convert" }
        for (row in 0 until height) {
            val chromaRow = row shr 1
            val uRow = u.start + chromaRow * u.rowStride
            val vRow = v.start + chromaRow * v.rowStride
            val yRow = y.start + row * y.rowStride
            val aRow = alphaPlane.start + row * alphaPlane.rowStride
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

    /** The frame last copied, in sizes and lengths only, for a debug log of one that could not be converted. */
    fun describe(): String =
        "decoded $width×$height, alpha ${alphaSize ?: "none"}, planes " +
            listOf(y, u, v, alphaPlane).joinToString { "${it.length}/${it.rowStride}/${it.pixelStride}" }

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
        var length = 0
            private set
        var start = 0
            private set
        var rowStride = 0
            private set
        var pixelStride = 0
            private set
        var columns = IntArray(0)
            private set
        private var columnsStride = 0

        /**
         * Copies [plane] if it holds [rows] rows of [samples] samples from its start; false, copying nothing, if it is
         * too short or its strides make no sense. Luma is read one byte per sample, as the platform lays it out.
         */
        fun read(
            plane: PlaneBuffer,
            rows: Int,
            samples: Int,
            luma: Boolean,
        ): Boolean {
            // The decoder's buffer, handed back once the frame is copied: read from its start, without a copy of it.
            val buffer = plane.buffer
            buffer.rewind()
            length = buffer.remaining()
            rowStride = plane.rowStride
            pixelStride = plane.pixelStride
            val last = plane.start + (rows - 1L) * plane.rowStride + (samples - 1L) * plane.pixelStride
            val fits =
                plane.start >= 0 &&
                    plane.rowStride > 0 &&
                    plane.pixelStride > 0 &&
                    (!luma || plane.pixelStride == 1) &&
                    last < length
            if (!fits) return false
            if (bytes.size < length) bytes = ByteArray(length)
            buffer.get(bytes, 0, length)
            start = plane.start
            if (!luma && (pixelStride != columnsStride || columns.size != samples)) {
                columnsStride = pixelStride
                columns = IntArray(samples) { it * columnsStride }
            }
            return true
        }
    }

    /** A decoded picture: its visible [width] × [height] and its [planes] (luma, then Cb and Cr where there are). */
    class Picture(
        val width: Int,
        val height: Int,
        val planes: List<PlaneBuffer>,
    )

    /**
     * A plane as the decoder hands it over: its bytes, where the visible picture starts in them ([start]), and the bytes
     * from one row, or one sample, to the next.
     */
    class PlaneBuffer(
        val buffer: ByteBuffer,
        val rowStride: Int,
        val pixelStride: Int,
        val start: Int = 0,
    )

    private companion object {
        /** Stickers are 512 pixels a side at most: a picture far larger is not one, and is not converted. */
        const val MAX_SIDE = 2048
        const val COLOUR_PLANES = 3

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
