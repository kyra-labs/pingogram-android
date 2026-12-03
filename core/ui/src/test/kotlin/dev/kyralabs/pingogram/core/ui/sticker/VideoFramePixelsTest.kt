package dev.kyralabs.pingogram.core.ui.sticker

import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.PlaneBuffer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

/** [VideoFramePixels] on small frames laid out the ways the platform's decoders lay them out. */
class VideoFramePixelsTest {
    @Test
    fun `converts BT 601 limited range black, white and red`() {
        val pixels = VideoFramePixels(width = 2, height = 2)
        val out = IntArray(4)

        for ((sample, argb) in listOf(
            Yuv(16, 128, 128) to BLACK,
            Yuv(235, 128, 128) to WHITE,
            Yuv(81, 90, 240) to RED,
        )) {
            pixels.colour(
                plane(sample.y, sample.y, sample.y, sample.y, rowStride = 2),
                plane(sample.u),
                plane(sample.v),
            )
            pixels.alpha(null)
            pixels.toArgb(out)
            assertEquals(hex(IntArray(4) { argb }), hex(out))
        }
    }

    @Test
    fun `takes each pixel's alpha from the alpha stream's luma, and is opaque without one`() {
        val pixels = VideoFramePixels(width = 2, height = 1)
        val out = IntArray(2)
        pixels.colour(plane(235, 235), plane(128), plane(128))

        pixels.alpha(plane(0, 128))
        pixels.toArgb(out)
        assertEquals(hex(intArrayOf(0x00FFFFFF, 0x80FFFFFF.toInt())), hex(out))

        pixels.alpha(null)
        pixels.toArgb(out)
        assertEquals(hex(intArrayOf(WHITE, WHITE)), hex(out))
    }

    @Test
    fun `shares each chroma sample between two columns and two rows, past the row padding`() {
        val pixels = VideoFramePixels(width = 4, height = 2)
        val out = IntArray(8)
        // Rows padded to 6 bytes of luma and 3 of chroma: the padding is never read as a pixel.
        val luma = plane(16, 16, 16, 16, PAD, PAD, 16, 16, 16, 16, PAD, PAD, rowStride = 6)

        pixels.colour(luma, plane(128, 128, PAD, rowStride = 3), plane(128, 255, PAD, rowStride = 3))
        pixels.alpha(null)
        pixels.toArgb(out)

        val left = pixelOf(Yuv(16, 128, 128))
        val right = pixelOf(Yuv(16, 128, 255))
        assertEquals(hex(intArrayOf(left, left, right, right, left, left, right, right)), hex(out))
    }

    @Test
    fun `reads interleaved chroma, two bytes apart`() {
        val pixels = VideoFramePixels(width = 2, height = 2)
        val out = IntArray(4)
        // Semi-planar: Cb and Cr alternate in one buffer, each plane starting one byte apart.
        val interleaved = byteArrayOf(90.toByte(), 240.toByte())
        val cb = PlaneBuffer(ByteBuffer.wrap(interleaved), rowStride = 2, pixelStride = 2)
        val cr = PlaneBuffer(ByteBuffer.wrap(interleaved, 1, 1).slice(), rowStride = 2, pixelStride = 2)

        pixels.colour(plane(81, 81, 81, 81, rowStride = 2), cb, cr)
        pixels.alpha(null)
        pixels.toArgb(out)

        assertEquals(hex(IntArray(4) { RED }), hex(out))
    }

    @Test
    fun `fills the last column of an odd width from the last chroma sample`() {
        val pixels = VideoFramePixels(width = 3, height = 1)
        val out = IntArray(3)

        pixels.colour(plane(235, 235, 81), plane(128, 90), plane(128, 240))
        pixels.alpha(plane(255, 255, 255))
        pixels.toArgb(out)

        assertEquals(hex(intArrayOf(WHITE, WHITE, RED)), hex(out))
    }

    private data class Yuv(
        val y: Int,
        val u: Int,
        val v: Int,
    )

    /** What one pixel of [sample] converts to, through the class under test. */
    private fun pixelOf(sample: Yuv): Int {
        val pixels = VideoFramePixels(width = 1, height = 1)
        pixels.colour(plane(sample.y), plane(sample.u), plane(sample.v))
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
