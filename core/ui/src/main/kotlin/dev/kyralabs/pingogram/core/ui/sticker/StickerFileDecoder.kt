package dev.kyralabs.pingogram.core.ui.sticker

import java.io.File
import java.io.IOException

/**
 * Decodes each sticker file with the decoder of its format, told by its first bytes: [video] for a WebM file (an EBML
 * header), [animated] for anything else (TGS, gzipped Lottie). [AnimatedStickers] knows only file ids, not formats.
 */
class StickerFileDecoder(
    private val animated: StickerAnimationDecoder,
    private val video: StickerAnimationDecoder,
) : StickerAnimationDecoder {
    override fun decode(file: File): StickerAnimation? = if (isWebm(file)) video.decode(file) else animated.decode(file)

    private fun isWebm(file: File): Boolean =
        try {
            file.inputStream().use { input ->
                val head = ByteArray(EBML_MAGIC.size)
                // A local file reads short only at its end.
                input.read(head) == head.size && head.contentEquals(EBML_MAGIC)
            }
        } catch (_: IOException) {
            false
        }

    private companion object {
        /** The EBML header's ID, with which every WebM file begins. */
        val EBML_MAGIC = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    }
}
