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
    private val results = StringBuilder()

    @Before
    fun androidTenOrLater() = assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)

    /** The decoder's own buffers, which a decoder may fill in any YUV layout its gralloc picks. */
    @Test
    fun privateBuffers() = probeBuffers("PRIVATE", ImageFormat.PRIVATE)

    /** Buffers asked for in RGBA, the format HWUI wraps; a decoder writes YUV, so this shows what it does then. */
    @Test
    fun rgbaBuffers() = probeBuffers("RGBA_8888", PixelFormat.RGBA_8888)

    /** The fallback: both streams decoded to CPU memory, then converted to one ARGB bitmap per frame. */
    @Test
    fun cpuFallback() {
        val colour = FrameDecoder.open(COLOUR_ASSET, surface = null)
        val alpha = FrameDecoder.open(ALPHA_ASSET, surface = null)
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(SIZE * SIZE)
        val decode = Timings()
        val convert = Timings()
        try {
            repeat(LOOPS) { loop ->
                colour.rewind()
                alpha.rewind()
                do {
                    val started = SystemClock.elapsedRealtimeNanos()
                    val c = colour.next()
                    val a = alpha.next()
                    val decoded = SystemClock.elapsedRealtimeNanos()
                    if (c != null && a != null) {
                        colour.image(c).use { yuv -> alpha.image(a).use { mask -> toArgb(yuv, mask, pixels, SIZE) } }
                        bitmap.setPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
                        val converted = SystemClock.elapsedRealtimeNanos()
                        // The first loop warms the codecs and the JIT.
                        if (loop > 0) {
                            decode += decoded - started
                            convert += converted - decoded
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
        report("cpu fallback, per frame: decode both streams $decode; convert to ARGB $convert")
        report("budget: one sticker per render thread at 30 fps is ${FRAME_BUDGET_MS} ms a frame")
        flush("cpuFallback")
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
            flush(name)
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

    private fun report(line: String) {
        Log.i(TAG, line)
        results.appendLine(line)
    }

    /** Writes the results where Gradle copies them back from the device, when the runner names such a place. */
    private fun flush(test: String) {
        val directory = InstrumentationRegistry.getArguments().getString(OUTPUT_DIR_ARGUMENT) ?: return
        File(directory, "VideoStickerProbe-$test.txt").writeText(results.toString())
    }

    /** Mean and worst of a series of durations, in milliseconds. */
    private class Timings {
        private var count = 0
        private var total = 0L
        private var worst = 0L

        operator fun plusAssign(nanos: Long) {
            count++
            total += nanos
            worst = maxOf(worst, nanos)
        }

        override fun toString(): String =
            "mean %.2f ms, worst %.2f ms over %d frames".format(
                total / count.coerceAtLeast(1) / NANOS_PER_MS,
                worst / NANOS_PER_MS,
                count,
            )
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
        const val NANOS_PER_MS = 1_000_000.0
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
