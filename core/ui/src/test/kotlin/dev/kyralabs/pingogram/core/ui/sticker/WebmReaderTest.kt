package dev.kyralabs.pingogram.core.ui.sticker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [WebmReader] on two video stickers made with ffmpeg and libvpx: `sticker/transparent.webm`, 64 × 64 at 30 fps for
 * a second, a disc on transparent corners (alpha in BlockAdditions), and `sticker/opaque.webm`, the same without alpha
 * (SimpleBlocks).
 */
class WebmReaderTest {
    @Test
    fun `reads a sticker's size, frame rate and frames in order`() {
        val video = read("transparent.webm")

        assertEquals(listOf(64, 64, 30), listOf(video.width, video.height, video.frames.size))
        assertEquals(33_333L, video.frameDurationUs)
        assertEquals(listOf(0L, 33_000L, 967_000L), listOf(0, 1, 29).map { video.frames[it].timeUs })
    }

    @Test
    fun `gives each frame of a transparent sticker its alpha stream`() {
        val video = read("transparent.webm")

        assertTrue(video.hasAlpha)
        assertTrue(video.frames.all { it.alpha != null })
        assertEquals(listOf(1_752, 522), listOf(video.frames[0].data.size, video.frames[0].alpha?.size))
    }

    @Test
    fun `reads an opaque sticker without alpha`() {
        val video = read("opaque.webm")

        assertFalse(video.hasAlpha)
        assertEquals(listOf(30, 1_729), listOf(video.frames.size, video.frames[0].data.size))
    }

    @Test
    fun `marks only the first frame as a keyframe, from block flags or the absence of a reference`() {
        for (name in listOf("transparent.webm", "opaque.webm")) {
            val frames = read(name).frames
            assertEquals(name, listOf(0), frames.indices.filter { frames[it].keyframe })
        }
    }

    @Test
    fun `hands over each frame and alpha stream from the start of its VP9 frame`() {
        val frames = read("transparent.webm").frames

        // Every VP9 frame begins with the frame marker, binary 10, in its first two bits.
        val payloads = frames.map { it.data } + frames.mapNotNull { it.alpha }
        val markers = payloads.map { it[0].toInt() and FRAME_MARKER_BITS }.toIntArray()
        assertArrayEquals(IntArray(payloads.size) { VP9_FRAME_MARKER }, markers)
    }

    @Test
    fun `reads a damaged file as null`() {
        val bytes = bytes("transparent.webm")

        assertNull(WebmReader.read(bytes.copyOf(bytes.size / 2)))
    }

    @Test
    fun `reads a file that is not WebM as null`() {
        assertNull(WebmReader.read(bytes("pulse.json")))
        assertNull(WebmReader.read(ByteArray(0)))
    }

    private fun read(name: String): WebmVideo = requireNotNull(WebmReader.read(bytes(name))) { "$name read as null" }

    private fun bytes(name: String): ByteArray =
        requireNotNull(WebmReaderTest::class.java.getResource("/sticker/$name")) { "missing $name" }.readBytes()

    private companion object {
        const val FRAME_MARKER_BITS = 0xC0
        const val VP9_FRAME_MARKER = 0x80
    }
}
