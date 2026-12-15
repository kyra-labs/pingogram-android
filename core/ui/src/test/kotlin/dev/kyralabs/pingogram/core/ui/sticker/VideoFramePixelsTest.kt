package dev.kyralabs.pingogram.core.ui.sticker

import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.Picture
import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.PlaneBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** [VideoFramePixels] on small frames laid out the ways the platform's decoders lay them out. */
class VideoFramePixelsTest {
    @Test
    fun `converts BT 601 limited range black, white and red`() {
        val pixels = VideoFramePixels()
        val out = IntArray(4)

        for ((sample, argb) in listOf(
            Yuv(16, 128, 128) to BLACK,
            Yuv(235, 128, 128) to WHITE,
            Yuv(81, 90, 240) to RED,
        )) {
            pixels.colour(
                Picture(
                    2,
                    2,
                    listOf(
                        plane(sample.y, sample.y, sample.y, sample.y, rowStride = 2),
                        plane(sample.u),
                        plane(sample.v),
                    ),
                ),
            )
            pixels.alpha(null)
            pixels.toArgb(out)
            assertEquals(hex(IntArray(4) { argb }), hex(out))
        }
    }

    @Test
    fun `takes each pixel's alpha from the alpha stream's luma, and is opaque without one`() {
        val pixels = VideoFramePixels()
        val out = IntArray(2)
        pixels.colour(Picture(2, 1, listOf(plane(235, 235), plane(128), plane(128))))

        pixels.alpha(Picture(2, 1, listOf(plane(0, 128))))
        pixels.toArgb(out)
        assertEquals(hex(intArrayOf(0x00FFFFFF, 0x80FFFFFF.toInt())), hex(out))

        pixels.alpha(null)
        pixels.toArgb(out)
        assertEquals(hex(intArrayOf(WHITE, WHITE)), hex(out))
    }

    @Test
    fun `shares each chroma sample between two columns and two rows, past the row padding`() {
        val pixels = VideoFramePixels()
        val out = IntArray(8)
        // Rows padded to 6 bytes of luma and 3 of chroma: the padding is never read as a pixel.
        val luma = plane(16, 16, 16, 16, PAD, PAD, 16, 16, 16, 16, PAD, PAD, rowStride = 6)

        pixels.colour(
            Picture(4, 2, listOf(luma, plane(128, 128, PAD, rowStride = 3), plane(128, 255, PAD, rowStride = 3))),
        )
        pixels.alpha(null)
        pixels.toArgb(out)

        val left = pixelOf(Yuv(16, 128, 128))
        val right = pixelOf(Yuv(16, 128, 255))
        assertEquals(hex(intArrayOf(left, left, right, right, left, left, right, right)), hex(out))
    }

    @Test
    fun `reads interleaved chroma, two bytes apart`() {
        val pixels = VideoFramePixels()
        val out = IntArray(4)
        // Semi-planar: Cb and Cr alternate in one buffer, each plane starting one byte apart.
        val interleaved = byteArrayOf(90.toByte(), 240.toByte())
        val cb = PlaneBuffer(ByteBuffer.wrap(interleaved), rowStride = 2, pixelStride = 2)
        val cr = PlaneBuffer(ByteBuffer.wrap(interleaved, 1, 1).slice(), rowStride = 2, pixelStride = 2)

        pixels.colour(Picture(2, 2, listOf(plane(81, 81, 81, 81, rowStride = 2), cb, cr)))
        pixels.alpha(null)
        pixels.toArgb(out)

        assertEquals(hex(IntArray(4) { RED }), hex(out))
    }

    @Test
    fun `fills the last column of an odd width from the last chroma sample`() {
        val pixels = VideoFramePixels()
        val out = IntArray(3)

        pixels.colour(Picture(3, 1, listOf(plane(235, 235, 81), plane(128, 90), plane(128, 240))))
        pixels.alpha(Picture(3, 1, listOf(plane(255, 255, 255))))
        pixels.toArgb(out)

        assertEquals(hex(intArrayOf(WHITE, WHITE, RED)), hex(out))
    }

    @Test
    fun `reads from where the visible picture starts in each plane`() {
        val pixels = VideoFramePixels()
        val out = IntArray(2)
        // Cropped one row down and two columns right: luma starts at row 1, column 2; chroma at row 0, column 1.
        val luma = PlaneBuffer(bytes(16, 16, 16, 16, 16, 16, 235, 235), rowStride = 4, pixelStride = 1, start = 6)
        val cb = PlaneBuffer(bytes(PAD, 128), rowStride = 2, pixelStride = 1, start = 1)
        val cr = PlaneBuffer(bytes(PAD, 128), rowStride = 2, pixelStride = 1, start = 1)

        pixels.colour(Picture(2, 1, listOf(luma, cb, cr)))
        pixels.alpha(null)
        pixels.toArgb(out)

        assertEquals(hex(intArrayOf(WHITE, WHITE)), hex(out))
    }

    @Test
    fun `takes a frame's size from its picture, not from the file`() {
        val pixels = VideoFramePixels()

        pixels.colour(Picture(480, 320, colourPlanes(480, 320)))
        pixels.alpha(null)

        assertTrue(pixels.ready)
        assertEquals(480 to 320, pixels.width to pixels.height)
        val out = IntArray(480 * 320).also { pixels.toArgb(it) }
        assertEquals(WHITE, out.last())
    }

    @Test
    fun `does not convert a picture whose chroma plane is shorter than its size needs, as in the crash`() {
        val pixels = VideoFramePixels()
        // The crash: a 38,400-byte Cb plane, 240 × 160 samples, read as if the picture were 512 × 512.
        val planes = colourPlanes(512, 512).toMutableList()
        planes[1] = PlaneBuffer(ByteBuffer.wrap(ByteArray(38_400)), rowStride = 240, pixelStride = 1)

        pixels.colour(Picture(512, 512, planes))
        pixels.alpha(null)

        assertFalse(pixels.ready)
    }

    @Test
    fun `does not convert a picture with a truncated luma, chroma or alpha plane`() {
        val pixels = VideoFramePixels()
        for (index in 0..2) {
            val planes = colourPlanes(4, 4).toMutableList()
            planes[index] = truncated(planes[index])
            pixels.colour(Picture(4, 4, planes))
            pixels.alpha(null)
            assertFalse("plane $index", pixels.ready)
        }

        pixels.colour(Picture(4, 4, colourPlanes(4, 4)))
        pixels.alpha(Picture(4, 4, listOf(truncated(colourPlanes(4, 4)[0]))))
        assertFalse("alpha", pixels.ready)
    }

    @Test
    fun `does not convert a frame whose alpha is another size, rather than draw it opaque`() {
        val pixels = VideoFramePixels()

        pixels.colour(Picture(4, 4, colourPlanes(4, 4)))
        pixels.alpha(Picture(2, 2, listOf(colourPlanes(2, 2)[0])))

        assertFalse(pixels.ready)
    }

    @Test
    fun `does not convert a picture with strides that make no sense`() {
        val pixels = VideoFramePixels()
        val planes = colourPlanes(4, 4).toMutableList()
        planes[2] = PlaneBuffer(planes[2].buffer, rowStride = -2, pixelStride = 1)

        pixels.colour(Picture(4, 4, planes))
        pixels.alpha(null)

        assertFalse(pixels.ready)
    }

    /** White planes of a [width] × [height] picture, each just long enough. */
    private fun colourPlanes(
        width: Int,
        height: Int,
    ): List<PlaneBuffer> {
        val chromaWidth = (width + 1) / 2
        val chromaHeight = (height + 1) / 2
        return listOf(
            PlaneBuffer(ByteBuffer.wrap(ByteArray(width * height) { 235.toByte() }), width, pixelStride = 1),
            PlaneBuffer(ByteBuffer.wrap(ByteArray(chromaWidth * chromaHeight) { 128.toByte() }), chromaWidth, 1),
            PlaneBuffer(ByteBuffer.wrap(ByteArray(chromaWidth * chromaHeight) { 128.toByte() }), chromaWidth, 1),
        )
    }

    /** [plane] one byte short of what it must hold. */
    private fun truncated(plane: PlaneBuffer): PlaneBuffer {
        val length = plane.buffer.capacity() - 1
        return PlaneBuffer(ByteBuffer.wrap(ByteArray(length)), plane.rowStride, plane.pixelStride)
    }

    private fun bytes(vararg values: Int) = ByteBuffer.wrap(ByteArray(values.size) { values[it].toByte() })

    private data class Yuv(
        val y: Int,
        val u: Int,
        val v: Int,
    )

    /** What one pixel of [sample] converts to, through the class under test. */
    private fun pixelOf(sample: Yuv): Int {
        val pixels = VideoFramePixels()
        pixels.colour(Picture(1, 1, listOf(plane(sample.y), plane(sample.u), plane(sample.v))))
        pixels.alpha(null)
        return IntArray(1).also { pixels.toArgb(it) }[0]
    }

    private fun plane(
        vararg samples: Int,
        rowStride: Int = samples.size,
    ) = PlaneBuffer(ByteBuffer.wrap(ByteArray(samples.size) { samples[it].toByte() }), rowStride, pixelStride = 1)

    private fun hex(pixels: IntArray) = pixels.joinToString { "%08X".format(it) }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFFF0000.toInt()
        const val PAD = 0x7F
    }
}
