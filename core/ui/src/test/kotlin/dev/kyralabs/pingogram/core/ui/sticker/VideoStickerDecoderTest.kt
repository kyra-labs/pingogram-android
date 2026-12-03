package dev.kyralabs.pingogram.core.ui.sticker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** [VideoStickerDecoder] on the test stickers of [WebmReaderTest], with decoders that are never opened. */
class VideoStickerDecoderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val decoder = VideoStickerDecoder(playable = { true }, open = { _, _ -> error("not opened to decode") })

    @Test
    fun `decodes a video sticker into its frames at its frame rate`() {
        val animation = requireNotNull(decoder.decode(fixture("transparent.webm")))

        assertEquals(30, animation.frameCount)
        assertEquals(30f, animation.frameRate, 0.01f)
    }

    @Test
    fun `counts the frames and alpha streams it holds as its size`() {
        val file = fixture("transparent.webm")
        val video = requireNotNull(WebmReader.read(file.readBytes()))

        val animation = requireNotNull(decoder.decode(file))

        assertEquals(video.frames.sumOf { it.data.size + (it.alpha?.size ?: 0) }, animation.byteCount)
    }

    @Test
    fun `decodes nothing where video stickers cannot play, so each shows its still`() {
        val decoder = VideoStickerDecoder(playable = { false }, open = { _, _ -> error("not opened") })

        assertNull(decoder.decode(fixture("transparent.webm")))
    }

    @Test
    fun `decodes nothing from a file that is not a video sticker`() {
        assertNull(decoder.decode(fixture("pulse.json")))
        assertNull(decoder.decode(File(folder.root, "missing.webm")))
        assertNull(decoder.decode(folder.newFile("empty.webm")))
    }

    @Test
    fun `takes the frame rate from the frames' times when the file gives no frame duration`() {
        val frames =
            List(4) { WebmVideo.Frame(timeUs = it * 40_000L, keyframe = it == 0, data = ByteArray(1), alpha = null) }

        val animation =
            VideoStickerAnimation(WebmVideo(2, 2, frameDurationUs = null, frames)) { _, _ -> error("not opened") }

        assertEquals(25f, animation.frameRate, 0.01f)
    }

    private fun fixture(name: String): File =
        File(folder.root, name).apply {
            writeBytes(requireNotNull(VideoStickerDecoderTest::class.java.getResource("/sticker/$name")).readBytes())
        }
}
