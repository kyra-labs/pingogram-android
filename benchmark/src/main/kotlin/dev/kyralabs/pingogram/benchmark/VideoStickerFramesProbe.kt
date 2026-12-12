package dev.kyralabs.pingogram.benchmark

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Whether a video sticker's frames can reach the screen without a copy on the CPU
 * (`docs/adr/0048-animated-content-plays-in-the-chat.md`): the platform's software VP9 decoder writes into an
 * [ImageReader]'s GPU buffers, and `Bitmap.wrapHardwareBuffer` makes a hardware bitmap of a buffer only in a format
 * HWUI maps to a colour type ([WRAPPABLE]). Also times decoding and the CPU fallback (YUV to ARGB) apart. Needs a
 * device with Android 10 or later, where stickers play; prints to logcat (tag `VideoStickerProbe`) and to
 * `build/outputs/connected_android_test_additional_output`.
 */
@RunWith(AndroidJUnit4::class)
@RequiresApi(Build.VERSION_CODES.Q)
class VideoStickerFramesProbe {
    /** Where Gradle copies files back from the phone, when the runner names such a place. */
    private val output =
        InstrumentationRegistry.getArguments().getString(OUTPUT_DIR_ARGUMENT)?.let { File(it, "VideoStickerProbe.txt") }

    @Before
    fun androidTenOrLater() = assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)

    /** The decoder's own buffers, which a decoder may fill in any YUV layout its gralloc picks. */
    @Test
    fun privateBuffers() = probeBuffers("PRIVATE", ImageFormat.PRIVATE)

    /** Buffers asked for in RGBA, the format HWUI wraps; a decoder writes YUV, so this shows what it does then. */
    @Test
    fun rgbaBuffers() = probeBuffers("RGBA_8888", PixelFormat.RGBA_8888)

    /**
     * The fallback as first measured: both streams decoded to CPU memory, then each pixel read from the decoder's
     * buffers with `ByteBuffer.get(index)` and converted to ARGB. Kept to compare with [cpuFallbackCopied].
     */
    @Test
    fun cpuFallbackDirect() {
        fallback("cpuFallbackDirect", directConversion(SIZE))
    }

    /** The fallback with each plane copied once per frame into arrays, then converted from them ([CopiedPlanes]). */
    @Test
    fun cpuFallbackCopied() {
        fallback("cpuFallbackCopied", copiedConversion(SIZE))
    }

    /** Two stickers at once, as the sticker pipeline's two render threads play them: [cpuFallbackCopied] on each. */
    @Test
    fun cpuFallbackCopiedTwoAtOnce() {
        val threads = Executors.newFixedThreadPool(2)
        try {
            val runs =
                listOf(1, 2).map { n ->
                    threads.submit { fallback("cpuFallbackCopiedTwoAtOnce, sticker $n", copiedConversion(SIZE)) }
                }
            for (run in runs) run.get()
        } finally {
            threads.shutdown()
        }
    }

    /** Decodes the colour and alpha streams together, [LOOPS] times, and converts each frame with [conversion]. */
    private fun fallback(
        label: String,
        conversion: FrameConversion,
    ) {
        val colour = FrameDecoder.open(COLOUR_ASSET, surface = null)
        val alpha = FrameDecoder.open(ALPHA_ASSET, surface = null)
        report("$label: colour $colour; alpha $alpha")
        val stages = Stages()
        try {
            repeat(LOOPS) { loop ->
                // The first loop warms the codecs and the JIT.
                stages.counting = loop > 0
                colour.rewind()
                alpha.rewind()
                do {
                    val (c, a) = stages.time("decode both streams") { colour.next() to alpha.next() }
                    if (c != null && a != null) {
                        colour.image(c).use { yuv ->
                            alpha.image(a).use { mask -> conversion.convert(yuv, mask, stages) }
                        }
                    }
                    c?.let(colour::release)
                    a?.let(alpha::release)
                } while (c != null && a != null)
            }
        } finally {
            colour.close()
            alpha.close()
        }
        report("$label, per frame: $stages")
        report("$label, budget: one sticker per render thread at 30 fps is $FRAME_BUDGET_MS ms a frame")
    }

    private fun probeBuffers(
        name: String,
        format: Int,
    ) {
        val thread = HandlerThread("VideoStickerProbe").apply { start() }
        val images = LinkedBlockingQueue<Image>()
        val reader =
            ImageReader.newInstance(SIZE, SIZE, format, MAX_IMAGES, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        var refused: UnsupportedOperationException? = null
        reader.setOnImageAvailableListener(
            {
                // Before Android 17, an image in another format than the reader's throws here.
                try {
                    it.acquireNextImage()?.let(images::put)
                } catch (e: UnsupportedOperationException) {
                    refused = e
                }
            },
            Handler(thread.looper),
        )
        report("$name reader: format 0x${reader.imageFormat.toString(HEX)}, usage GPU_SAMPLED_IMAGE")
        try {
            val decoder = FrameDecoder.open(COLOUR_ASSET, reader.surface)
            report("$name: $decoder")
            try {
                val index = decoder.next()
                report("$name decoder output format: ${decoder.outputFormat}")
                if (index != null) decoder.render(index)
                images.poll(IMAGE_TIMEOUT_MS, TimeUnit.MILLISECONDS)?.use { describe(name, it) }
                    ?: report("$name: no image reached the reader in $IMAGE_TIMEOUT_MS ms; refused: $refused")
            } finally {
                decoder.close()
            }
        } catch (e: IllegalStateException) {
            // MediaCodec.CodecException is one: the codec refused the surface or failed on it.
            report("$name: the decoder failed: $e")
        } catch (e: IllegalArgumentException) {
            report("$name: the decoder refused the surface: $e")
        } finally {
            reader.close()
            thread.quitSafely()
        }
    }

    /** What [image] holds, and whether its buffer wraps as a hardware bitmap. */
    private fun describe(
        name: String,
        image: Image,
    ) {
        val buffer = image.hardwareBuffer
        report("$name image: format 0x${image.format.toString(HEX)}, ${image.width} x ${image.height}")
        if (buffer == null) {
            report("$name: the image has no HardwareBuffer")
            return
        }
        buffer.use {
            report("$name buffer: format 0x${it.format.toString(HEX)}, usage 0x${it.usage.toString(HEX)}")
            // HWUI's Color.cpp gives any other format kUnknown_SkColorType, which may abort the process rather than
            // return null, so the call is made only for a format it maps.
            if (it.format in WRAPPABLE) {
                val bitmap = Bitmap.wrapHardwareBuffer(it, null)
                report("$name: wrapHardwareBuffer gave ${bitmap?.config ?: "null"}, no CPU copy")
            } else {
                report("$name: not wrapped, HWUI maps no colour type to format 0x${it.format.toString(HEX)}")
            }
        }
    }

    /** Logs [line] and adds it to [output] at once, so a run that stops early keeps what it found. */
    @Synchronized
    private fun report(line: String) {
        Log.i(TAG, line)
        output?.appendText(line + "\n")
    }

    private companion object {
        const val TAG = "VideoStickerProbe"
        const val COLOUR_ASSET = "video-sticker-alpha.webm"
        const val ALPHA_ASSET = "video-sticker-alpha-plane.webm"
        const val SIZE = 512
        const val MAX_IMAGES = 3
        const val LOOPS = 4
        const val IMAGE_TIMEOUT_MS = 2_000L
        const val FRAME_BUDGET_MS = 33.3
        const val HEX = 16
        const val OUTPUT_DIR_ARGUMENT = "additionalTestOutputDir"

        /** The `AHARDWAREBUFFER_FORMAT_*` values HWUI's `createImageInfo` maps to a colour type (libs/hwui/utils). */
        val WRAPPABLE =
            setOf(
                HardwareBuffer.RGBA_8888,
                HardwareBuffer.RGBX_8888,
                HardwareBuffer.RGB_565,
                HardwareBuffer.RGBA_1010102,
                HardwareBuffer.RGBA_FP16,
            )
    }
}
