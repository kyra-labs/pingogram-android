package dev.kyralabs.pingogram.benchmark

import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.view.Surface
import androidx.test.platform.app.InstrumentationRegistry

/**
 * One VP9 stream of a test asset through the platform's software decoder (`c2.android.vp9.decoder`), the one
 * `docs/adr/0048-animated-content-plays-in-the-chat.md` chose, or the phone's choice where it has no such decoder
 * ([pinned]); a frame at a time, to [surface] when there is one, otherwise to memory the CPU reads ([image]). For
 * [VideoStickerFramesProbe].
 */
internal class FrameDecoder private constructor(
    private val extractor: MediaExtractor,
    private val codec: MediaCodec,
    private val pinned: Boolean,
) : AutoCloseable {
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false

    /** The format of the decoder's output, once it has said; its `color-format` is the layout it writes. */
    var outputFormat: MediaFormat? = null
        private set

    /** Which decoder runs, for the results. */
    override fun toString(): String =
        if (pinned) {
            "decoder ${codec.name} (pinned)"
        } else {
            "decoder ${codec.name} (the phone's choice: it has no $DECODER)"
        }

    /** The index of the next decoded frame's output buffer, or null at the end of the stream. */
    fun next(): Int? {
        var index: Int? = null
        var ended = false
        while (index == null && !ended) {
            if (!inputDone) feed()
            val dequeued = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                dequeued == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    outputFormat = codec.outputFormat
                }

                dequeued >= 0 && info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 -> {
                    codec.releaseOutputBuffer(dequeued, false)
                    ended = true
                }

                dequeued >= 0 -> {
                    index = dequeued
                }
            }
        }
        return index
    }

    /** Frame [index] as the decoder wrote it, for the CPU to read; close it before [release]. */
    fun image(index: Int): Image = requireNotNull(codec.getOutputImage(index)) { "no image for output $index" }

    /** Gives frame [index] back without showing it. */
    fun release(index: Int) = codec.releaseOutputBuffer(index, false)

    /** Sends frame [index] to the surface. */
    fun render(index: Int) = codec.releaseOutputBuffer(index, true)

    /** Back to the first frame, for another loop. */
    fun rewind() {
        codec.flush()
        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        inputDone = false
    }

    override fun close() {
        codec.stop()
        codec.release()
        extractor.release()
    }

    private fun feed() {
        val input = codec.dequeueInputBuffer(TIMEOUT_US)
        if (input < 0) return
        val size = extractor.readSampleData(requireNotNull(codec.getInputBuffer(input)), 0)
        if (size < 0) {
            codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            inputDone = true
        } else {
            codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
            extractor.advance()
        }
    }

    companion object {
        private const val DECODER = "c2.android.vp9.decoder"
        private const val TIMEOUT_US = 10_000L

        /** A decoder for the VP9 stream of [asset], in the test APK's assets, writing to [surface] if given. */
        fun open(
            asset: String,
            surface: Surface?,
        ): FrameDecoder {
            val extractor = MediaExtractor()
            InstrumentationRegistry.getInstrumentation().context.assets.openFd(asset).use {
                extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            val track =
                (0 until extractor.trackCount).first {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_VIDEO_VP9
                }
            extractor.selectTrack(track)
            val pinned = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { it.name == DECODER }
            val codec =
                if (pinned) {
                    MediaCodec.createByCodecName(DECODER)
                } else {
                    MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_VP9)
                }
            codec.configure(extractor.getTrackFormat(track), surface, null, 0)
            codec.start()
            return FrameDecoder(extractor, codec, pinned)
        }
    }
}
