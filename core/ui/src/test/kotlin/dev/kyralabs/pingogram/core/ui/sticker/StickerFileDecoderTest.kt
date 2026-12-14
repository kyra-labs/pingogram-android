package dev.kyralabs.pingogram.core.ui.sticker

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** [StickerFileDecoder] sends each file to the decoder of its format. */
class StickerFileDecoderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val decoded = mutableListOf<String>()
    private val decoder =
        StickerFileDecoder(
            animated = { file -> null.also { decoded += "animated ${file.name}" } },
            video = { file -> null.also { decoded += "video ${file.name}" } },
        )

    @Test
    fun `sends WebM files to the video decoder and the others to the animated one`() {
        val webm =
            File(folder.root, "sticker.webm").apply {
                writeBytes(
                    requireNotNull(StickerFileDecoderTest::class.java.getResource("/sticker/opaque.webm")).readBytes(),
                )
            }
        val tgs = pulseTgs(folder.root)
        val short = File(folder.root, "short").apply { writeBytes(byteArrayOf(0x1A, 0x45)) }

        listOf(webm, tgs, short, File(folder.root, "missing")).forEach { decoder.decode(it) }

        assertEquals(listOf("video sticker.webm", "animated pulse.tgs", "animated short", "animated missing"), decoded)
    }
}
