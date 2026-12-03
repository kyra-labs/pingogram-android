package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Color
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.PlaneBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun renderer(
        video: WebmVideo,
        failAt: Int? = null,
    ) = VideoFrameRenderer(video) { FakeStream(video.width, video.height, failAt).also { streams += it } }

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

    /** Records its calls; every picture is white (or fully opaque, as an alpha stream's), [width] × [height]. */
    private class FakeStream(
        private val width: Int,
        private val height: Int,
        private val failAt: Int?,
    ) : VideoFrameStream {
        val calls = mutableListOf<String>()
        val data = mutableListOf<ByteArray>()
        var closed = false

        override fun restart() {
            calls += "restart"
        }

        override fun decode(
            index: Int,
            data: ByteArray,
            read: ((List<PlaneBuffer>) -> Unit)?,
        ): Boolean {
            calls += if (read != null) "$index kept" else "$index"
            this.data += data
            if (index == failAt) return false
            read?.invoke(listOf(plane(WHITE_LUMA, width), plane(NEUTRAL, width), plane(NEUTRAL, width)))
            return true
        }

        override fun close() {
            closed = true
        }

        private fun plane(
            value: Int,
            rowStride: Int,
        ) = PlaneBuffer(ByteBuffer.wrap(ByteArray(rowStride * height) { value.toByte() }), rowStride, pixelStride = 1)
    }

    private companion object {
        const val WHITE_LUMA = 235
        const val NEUTRAL = 128
        const val ALPHA_BYTE: Byte = 7
    }
}
