package dev.kyralabs.pingogram.core.ui.sticker

import java.io.File
import java.io.IOException

/**
 * [StickerAnimationDecoder] for video stickers (WebM, VP9 with alpha;
 * `docs/adr/0048-animated-content-plays-in-the-chat.md`): [WebmReader] reads the frames, and each renderer decodes
 * them on the platform's software VP9 decoder ([CodecFrameStream]). Where they cannot play ([playable] false: before
 * Android 10, or without that decoder), every file decodes to null and the sticker shows its still.
 */
class VideoStickerDecoder internal constructor(
    private val playable: () -> Boolean,
    private val open: (width: Int, height: Int) -> VideoFrameStream?,
) : StickerAnimationDecoder {
    constructor() : this({ playsHere }, CodecFrameStream::open)

    override fun decode(file: File): StickerAnimation? {
        val video = if (playable()) bytes(file)?.let(WebmReader::read) else null
        return video?.takeIf { it.frames.first().keyframe }?.let { VideoStickerAnimation(it, open) }
    }

    private fun bytes(file: File): ByteArray? =
        try {
            file.takeIf { it.length() in 1..MAX_FILE_BYTES }?.readBytes()
        } catch (_: IOException) {
            null
        }

    companion object {
        /** Video stickers are at most 256 KB; anything far larger is not one, and is not read into memory. */
        private const val MAX_FILE_BYTES = 1024L * 1024

        /** Whether video stickers play on this device. Blocking the first time: it lists the decoders. */
        val playsHere: Boolean get() = CodecFrameStream.available
    }
}

/** A video sticker's frames, which every renderer decodes on decoders of its own. */
internal class VideoStickerAnimation(
    private val video: WebmVideo,
    private val open: (width: Int, height: Int) -> VideoFrameStream?,
) : StickerAnimation {
    override val frameCount: Int = video.frames.size

    override val frameRate: Float = frameRate(video)

    override val byteCount: Int = video.frames.sumOf { it.data.size + (it.alpha?.size ?: 0) }

    override val isVideo: Boolean get() = true

    override fun newRenderer(): StickerFrameRenderer = VideoFrameRenderer(video) { open(video.width, video.height) }

    private companion object {
        const val MICROS_PER_SECOND = 1_000_000f
        const val DEFAULT_FRAME_RATE = 30f
        const val MAX_FRAME_RATE = 60f

        /** From the file's frame duration, else from its frames' times; 30 where neither says. */
        fun frameRate(video: WebmVideo): Float {
            val duration =
                video.frameDurationUs ?: video.frames
                    .takeIf { it.size >= 2 }
                    ?.let { (it.last().timeUs - it.first().timeUs) / (it.size - 1) }
            return duration?.takeIf { it > 0 }?.let { MICROS_PER_SECOND / it }?.coerceAtMost(MAX_FRAME_RATE)
                ?: DEFAULT_FRAME_RATE
        }
    }
}
