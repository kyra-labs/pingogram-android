package dev.kyralabs.pingogram.core.ui.sticker

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.Picture
import dev.kyralabs.pingogram.core.ui.sticker.VideoFramePixels.PlaneBuffer
import java.io.IOException
import java.nio.BufferOverflowException

/**
 * [VideoFrameStream] on the platform's software VP9 decoder ([DECODER]), the only one
 * `docs/adr/0048-animated-content-plays-in-the-chat.md` allows: hardware decoders differ from phone to phone, and a
 * sticker needs none. Synchronous and blocking, on the thread that renders: each frame is queued, then its picture
 * waited for, at most [FRAME_TIMEOUT_US], so a stuck decoder fails the sticker instead of the thread.
 */
internal class CodecFrameStream private constructor(
    width: Int,
    height: Int,
) : VideoFrameStream {
    private val codec =
        MediaCodec.createByCodecName(DECODER).apply {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_VP9, width, height)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            configure(format, null, null, 0)
            start()
        }
    private val info = MediaCodec.BufferInfo()

    override fun restart() = codec.flush()

    override fun decode(
        index: Int,
        data: ByteArray,
        read: ((Picture) -> Unit)?,
    ): Boolean =
        try {
            queue(index, data) && picture(index, read)
        } catch (_: IllegalStateException) {
            // MediaCodec.CodecException is one: the decoder broke on this file.
            false
        } catch (_: BufferOverflowException) {
            // A frame larger than the decoder's input buffer: not a sticker it can play.
            false
        }

    override fun close() {
        try {
            codec.stop()
        } catch (_: IllegalStateException) {
            // A decoder that broke cannot stop; it is released all the same.
        }
        codec.release()
    }

    /** Queues frame [index]; false if the decoder takes no input in time. */
    private fun queue(
        index: Int,
        data: ByteArray,
    ): Boolean {
        val input = codec.dequeueInputBuffer(FRAME_TIMEOUT_US)
        if (input >= 0) {
            val buffer = checkNotNull(codec.getInputBuffer(input)) { "no input buffer $input" }
            buffer.clear()
            buffer.put(data)
            // The frame's index stands for its time: the picture that comes out says which frame it is.
            codec.queueInputBuffer(input, 0, data.size, index.toLong(), 0)
        }
        return input >= 0
    }

    /** Waits for frame [index]'s picture, giving back any earlier one, and hands it to [read]. */
    private fun picture(
        index: Int,
        read: ((Picture) -> Unit)?,
    ): Boolean {
        val deadline = System.nanoTime() + FRAME_TIMEOUT_US * NANOS_PER_MICRO
        var shown: Boolean? = null
        while (shown == null && System.nanoTime() < deadline) {
            val output = codec.dequeueOutputBuffer(info, POLL_US)
            if (output >= 0) {
                if (info.presentationTimeUs == index.toLong()) shown = read == null || readImage(output, read)
                codec.releaseOutputBuffer(output, false)
            }
        }
        return shown == true
    }

    /** Hands [read] the picture of [output] at its visible size, its crop rectangle, whatever the format said. */
    private fun readImage(
        output: Int,
        read: (Picture) -> Unit,
    ): Boolean {
        val image = codec.getOutputImage(output) ?: return false
        image.use { frame ->
            val crop = frame.cropRect
            val planes =
                frame.planes.mapIndexed { index, plane ->
                    // Chroma planes hold one sample for every two pixels each way.
                    val shift = if (index == 0) 0 else 1
                    val start = (crop.top shr shift) * plane.rowStride + (crop.left shr shift) * plane.pixelStride
                    PlaneBuffer(plane.buffer, plane.rowStride, plane.pixelStride, start)
                }
            read(Picture(crop.width(), crop.height(), planes))
        }
        return true
    }

    companion object {
        const val DECODER = "c2.android.vp9.decoder"
        private const val FRAME_TIMEOUT_US = 500_000L
        private const val POLL_US = 5_000L
        private const val NANOS_PER_MICRO = 1_000L

        /**
         * A decoder for frames of [width] × [height]; null where the platform gives none, as when every instance it
         * allows is in use.
         */
        fun open(
            width: Int,
            height: Int,
        ): CodecFrameStream? =
            try {
                CodecFrameStream(width, height)
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: IllegalStateException) {
                // MediaCodec.CodecException is one: the decoder refused the format.
                null
            }

        /**
         * Whether video stickers play here: Android 10 or later, where [DECODER] is the platform's own, and the device
         * has it. Below that, or without it, each shows its still.
         */
        val available: Boolean by lazy {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { !it.isEncoder && it.name == DECODER }
        }
    }
}
