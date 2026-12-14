package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Color
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.Picture
import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.PlaneBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer

/** [VideoFrameRenderer] over decoders that record what they are asked and give flat white pictures. */
@RunWith(RobolectricTestRunner::class)
class VideoFrameRendererTest {
    private val streams = mutableListOf<FakeStream>()

    @Test
    fun `decodes every frame up to the one asked for, and converts only that one`() {
        val renderer = renderer(video(frames = 6))

        renderer.render(0, bitmap())
        renderer.render(3, bitmap())

        assertEquals(listOf("restart", "0 kept", "1", "2", "3 kept"), streams.single().calls)
    }

    @Test
    fun `starts again from the keyframe before a frame behind the last one, as when looping`() {
        val renderer = renderer(video(frames = 6, keyframes = setOf(0, 3)))

        renderer.render(5, bitmap())
        renderer.render(4, bitmap())

        assertEquals(listOf("restart", "3", "4", "5 kept", "restart", "3", "4 kept"), streams.single().calls)
    }

    @Test
    fun `decodes nothing again to draw the frame it last drew`() {
        val renderer = renderer(video(frames = 3))

        renderer.render(1, bitmap())
        renderer.render(1, bitmap())

        assertEquals(listOf("restart", "0", "1 kept"), streams.single().calls)
    }

    @Test
    fun `decodes the alpha stream beside the frames of a transparent sticker`() {
        val renderer = renderer(video(frames = 2, alpha = true))

        renderer.render(1, bitmap())

        val (colour, alpha) = streams
        assertEquals(listOf("restart", "0", "1 kept"), colour.calls)
        assertEquals(listOf("restart", "0", "1 kept"), alpha.calls)
        assertEquals(listOf(ALPHA_BYTE, ALPHA_BYTE), alpha.data.map { it.single() })
    }

    @Test
    fun `fails and closes its decoders when a frame does not decode`() {
        val renderer = renderer(video(frames = 3), failAt = 1)

        assertFalse(renderer.render(2, bitmap()))
        assertTrue(streams.single().closed)
    }

    @Test
    fun `fails when no decoder can be opened`() {
        val renderer = VideoFrameRenderer(video(frames = 2)) { null }

        assertFalse(renderer.render(1, bitmap()))
    }

    @Test
    fun `closes its decoders on release, and opens new ones from the keyframe for the next frame`() {
        val renderer = renderer(video(frames = 3))
        renderer.render(1, bitmap())

        renderer.release()
        renderer.render(2, bitmap())

        assertTrue(streams[0].closed)
        assertEquals(listOf("restart", "0", "1", "2 kept"), streams[1].calls)
    }

    @Test
    fun `draws the frame scaled to fit and centred, on a clear background`() {
        val renderer = renderer(video(frames = 1, width = 4, height = 2))
        val bitmap = createBitmap(8, 8).apply { eraseColor(Color.RED) }

        assertTrue(renderer.render(0, bitmap))

        assertEquals(Color.TRANSPARENT, bitmap.getPixel(4, 0))
        assertEquals(Color.WHITE, bitmap.getPixel(4, 4))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(4, 7))
    }

    @Test
    fun `draws a frame smaller than the file says at its own size, as in the crash`() {
        // The crash: the header says 512 × 512, the decoder gives 480 × 320 frames, whose Cb plane is 38,400 bytes.
        val renderer = renderer(video(frames = 1, width = 512, height = 512), pictureWidth = 480, pictureHeight = 320)
        val bitmap = createBitmap(48, 48).apply { eraseColor(Color.RED) }

        assertTrue(renderer.render(0, bitmap))

        assertEquals(
            38_400,
            streams
                .single()
                .lastPlanes[1]
                .buffer
                .capacity(),
        )
        // 480 × 320 fit into 48 × 48: 48 × 32, centred, with 8 clear rows above and below.
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(24, 4))
        assertEquals(Color.WHITE, bitmap.getPixel(24, 24))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(24, 44))
        assertNull(renderer.problem)
    }

    @Test
    fun `does not draw a frame whose planes are shorter than the size it says, and says why`() {
        val renderer =
            renderer(video(frames = 1, width = 512, height = 512), pictureWidth = 512, pictureHeight = 512) { planes ->
                planes.toMutableList().apply {
                    this[1] = PlaneBuffer(ByteBuffer.wrap(ByteArray(38_400)), rowStride = 240, pixelStride = 1)
                }
            }
        val bitmap = createBitmap(8, 8).apply { eraseColor(Color.RED) }

        assertFalse(renderer.render(0, bitmap))

        assertEquals(Color.RED, bitmap.getPixel(4, 4))
        val problem = checkNotNull(renderer.problem)
        assertTrue(problem, problem.startsWith("declared 512×512, decoded 512×512"))
        assertTrue(problem, "38400/240/1" in problem)
        assertTrue(streams.single().closed)
    }

    @Test
    fun `draws a frame larger than the file says at its own size`() {
        val renderer = renderer(video(frames = 1, width = 2, height = 2), pictureWidth = 8, pictureHeight = 4)
        val bitmap = createBitmap(8, 8).apply { eraseColor(Color.RED) }

        assertTrue(renderer.render(0, bitmap))

        // 8 × 4, not the header's square: two clear rows above and below.
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(4, 1))
        assertEquals(Color.WHITE, bitmap.getPixel(4, 4))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(4, 6))
    }

    @Test
    fun `follows frames that change size`() {
        var size = 4
        val renderer =
            VideoFrameRenderer(video(frames = 2)) {
                FakeStream(failAt = null, size = { size to size }).also { streams += it }
            }

        assertTrue(renderer.render(0, bitmap()))
        size = 6
        assertTrue(renderer.render(1, bitmap()))
    }

    @Test
    fun `does not draw a frame with a truncated luma, chroma or alpha plane`() {
        for (index in 0..2) {
            val renderer = renderer(video(frames = 1)) { planes -> planes.truncate(index) }
            assertFalse("plane $index", renderer.render(0, bitmap()))
            assertNotNull(renderer.problem)
        }
        val transparent = renderer(video(frames = 1, alpha = true), alphaPlanes = { it.truncate(0) })
        assertFalse("alpha", transparent.render(0, bitmap()))
        assertNotNull(transparent.problem)
    }

    @Test
    fun `does not draw a frame whose alpha is another size than its colour, rather than draw it opaque`() {
        var opened = 0
        val renderer =
            VideoFrameRenderer(video(frames = 1, alpha = true)) {
                // The colour stream first, then the alpha stream, at half its size.
                val side = if (opened++ == 0) 4 else 2
                FakeStream(failAt = null, size = { side to side }).also { streams += it }
            }
        val bitmap = createBitmap(4, 4).apply { eraseColor(Color.RED) }

        assertFalse(renderer.render(0, bitmap))

        assertEquals(Color.RED, bitmap.getPixel(2, 2))
        assertTrue(checkNotNull(renderer.problem).contains("alpha 2×2"))
    }

    private fun renderer(
        video: WebmVideo,
        failAt: Int? = null,
        pictureWidth: Int = video.width,
        pictureHeight: Int = video.height,
        alphaPlanes: (List<PlaneBuffer>) -> List<PlaneBuffer> = { it },
        planes: (List<PlaneBuffer>) -> List<PlaneBuffer> = { it },
    ): VideoFrameRenderer {
        var opened = 0
        return VideoFrameRenderer(video) {
            // A transparent sticker opens its colour stream, then its alpha stream.
            val edit = if (opened++ % 2 == 1 && video.frames.first().alpha != null) alphaPlanes else planes
            FakeStream(failAt, size = { pictureWidth to pictureHeight }, edit).also { streams += it }
        }
    }

    private fun List<PlaneBuffer>.truncate(index: Int) =
        toMutableList().apply {
            val plane = this[index]
            this[index] = PlaneBuffer(ByteBuffer.wrap(ByteArray(plane.buffer.capacity() - 1)), plane.rowStride, 1)
        }

    private fun video(
        frames: Int,
        keyframes: Set<Int> = setOf(0),
        alpha: Boolean = false,
        width: Int = 2,
        height: Int = 2,
    ) = WebmVideo(
        width,
        height,
        frameDurationUs = 33_333L,
        frames =
            List(frames) {
                WebmVideo.Frame(
                    timeUs = it * 33_000L,
                    keyframe = it in keyframes,
                    data = byteArrayOf(it.toByte()),
                    alpha = if (alpha) byteArrayOf(ALPHA_BYTE) else null,
                )
            },
    )

    private fun bitmap() = createBitmap(2, 2)

    /**
     * Records its calls; every picture is white (or fully opaque, as an alpha stream's), of the [size] it says then,
     * with planes just long enough unless [planes] changes them.
     */
    private class FakeStream(
        private val failAt: Int?,
        private val size: () -> Pair<Int, Int>,
        private val planes: (List<PlaneBuffer>) -> List<PlaneBuffer> = { it },
    ) : VideoFrameStream {
        val calls = mutableListOf<String>()
        val data = mutableListOf<ByteArray>()
        var closed = false
        var lastPlanes = emptyList<PlaneBuffer>()

        override fun restart() {
            calls += "restart"
        }

        override fun decode(
            index: Int,
            data: ByteArray,
            read: ((Picture) -> Unit)?,
        ): Boolean {
            calls += if (read != null) "$index kept" else "$index"
            this.data += data
            if (index == failAt) return false
            val (width, height) = size()
            val chromaWidth = (width + 1) / 2
            val chromaHeight = (height + 1) / 2
            lastPlanes =
                planes(
                    listOf(
                        plane(WHITE_LUMA, width, height),
                        plane(NEUTRAL, chromaWidth, chromaHeight),
                        plane(NEUTRAL, chromaWidth, chromaHeight),
                    ),
                )
            read?.invoke(Picture(width, height, lastPlanes))
            return true
        }

        override fun close() {
            closed = true
        }

        private fun plane(
            value: Int,
            rowStride: Int,
            rows: Int,
        ) = PlaneBuffer(ByteBuffer.wrap(ByteArray(rowStride * rows) { value.toByte() }), rowStride, pixelStride = 1)
    }

    private companion object {
        const val WHITE_LUMA = 235
        const val NEUTRAL = 128
        const val ALPHA_BYTE: Byte = 7
    }
}
