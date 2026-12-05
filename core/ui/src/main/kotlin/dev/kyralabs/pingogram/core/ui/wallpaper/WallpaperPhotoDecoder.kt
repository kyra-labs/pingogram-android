package dev.kyralabs.pingogram.core.ui.wallpaper

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.os.Build
import androidx.annotation.RequiresApi
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.allowRgb565
import coil3.request.bitmapConfig
import coil3.request.colorSpace
import coil3.request.maxBitmapSize
import coil3.request.premultipliedAlpha
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import okio.FileSystem
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Decodes a sharp photo wallpaper as Coil's own decoder does from Android 10 on (`ImageDecoder`, filling the window's
 * size and never enlarged, [wallpaperDecode]), but keeps only the columns any box the layer draws in can show: the
 * centre of the image, as wide as the widest box's shape, the window's or a phone-shaped preview's
 * ([PHONE_SCREEN_ASPECT_RATIO]). A conversation, its pane and a tile cover the window's height, so they show the whole
 * height and at most the window's share of the width; a landscape photo on a phone keeps a third of its columns.
 * As many columns are cut on each side, so each kept one is drawn where the whole photo's would be.
 *
 * Before Android 10 [Factory] decodes nothing and Coil's own decoder decodes the whole photo, as it did.
 */
internal class WallpaperPhotoDecoder(
    private val source: ImageDecoder.Source,
    private val closeable: AutoCloseable,
    private val options: Options,
    private val window: Pair<Int, Int>,
) : Decoder {
    // Only [Factory] makes one, from Android 10 on.
    @RequiresApi(Build.VERSION_CODES.Q)
    override suspend fun decode(): DecodeResult =
        closeable.use {
            var sampled = false
            val bitmap =
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val area =
                        wallpaperDecode(
                            info.size.width,
                            info.size.height,
                            window,
                            exact = options.precision == Precision.EXACT,
                            maxSize = options.maxBitmapSize,
                        )
                    sampled = area.sampled
                    if (area.width != info.size.width || area.height != info.size.height) {
                        decoder.setTargetSize(area.width, area.height)
                    }
                    area.crop?.let(decoder::setCrop)
                    decoder.configure()
                }
            DecodeResult(bitmap.asImage(), isSampled = sampled)
        }

    /** The rest as Coil sets it: its allocator, memory policy, color space and alpha. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun ImageDecoder.configure() {
        allocator =
            if (options.bitmapConfig == Bitmap.Config.HARDWARE) {
                ImageDecoder.ALLOCATOR_HARDWARE
            } else {
                ImageDecoder.ALLOCATOR_SOFTWARE
            }
        memorySizePolicy =
            if (options.allowRgb565) ImageDecoder.MEMORY_POLICY_LOW_RAM else ImageDecoder.MEMORY_POLICY_DEFAULT
        options.colorSpace?.let(::setTargetColorSpace)
        isUnpremultipliedRequired = !options.premultipliedAlpha
    }

    /** Decodes a request's photo file from Android 10 on; before, and for what is not a file, Coil's own decoder. */
    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            val window = options.size.pixels()
            // A wallpaper is a file TDLib downloaded, or one picked on the device ([PhotoPreviewWallpaperLayer]).
            val file = result.source.takeIf { it.fileSystem === FileSystem.SYSTEM }?.fileOrNull()
            return when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> null
                options.bitmapConfig !in DECODED_CONFIGS || window == null || file == null -> null
                else -> WallpaperPhotoDecoder(ImageDecoder.createSource(file.toFile()), result.source, options, window)
            }
        }
    }
}

/**
 * What [WallpaperPhotoDecoder] decodes of a [width] × [height] photo for a [window]: the size Coil's decoder would
 * scale it to ([sampled] when smaller; enlarged only when [exact]), and the centre columns it keeps of that, all its
 * rows, or null where it keeps all of it.
 */
internal class WallpaperDecode(
    val width: Int,
    val height: Int,
    val sampled: Boolean,
    val crop: Rect?,
)

/**
 * [WallpaperDecode] of a [width] × [height] photo filling [window]: Coil's size (`StaticImageDecoder`), then the centre
 * columns as wide as the widest box shows them and [ROUNDING_MARGIN] more, rounded up so the columns cut on each side
 * are as many: the kept ones stay centred, so each is drawn where it was.
 */
internal fun wallpaperDecode(
    width: Int,
    height: Int,
    window: Pair<Int, Int>,
    exact: Boolean = false,
    maxSize: Size = Size.ORIGINAL,
): WallpaperDecode {
    val (windowWidth, windowHeight) = window
    val multiplier =
        DecodeUtils.computeSizeMultiplier(width, height, windowWidth, windowHeight, Scale.FILL, maxSize)
    val sampled = multiplier < 1.0
    val scaled = sampled || exact
    val decodedWidth = if (scaled) (multiplier * width).roundToInt() else width
    val decodedHeight = if (scaled) (multiplier * height).roundToInt() else height
    val widest = max(windowWidth.toDouble() / windowHeight, PHONE_SCREEN_ASPECT_RATIO.toDouble()) * ROUNDING_MARGIN
    val shown = ceil(widest * decodedHeight).toInt()
    if (shown >= decodedWidth) return WallpaperDecode(decodedWidth, decodedHeight, sampled, crop = null)
    val kept = shown + (decodedWidth - shown) % 2
    val left = (decodedWidth - kept) / 2
    return WallpaperDecode(decodedWidth, decodedHeight, sampled, Rect(left, 0, left + kept, decodedHeight))
}

/** This size's width and height in pixels, or null where either is undefined. */
private fun Size.pixels(): Pair<Int, Int>? {
    val width = (width as? Dimension.Pixels)?.px ?: return null
    return (height as? Dimension.Pixels)?.px?.let { width to it }
}

/** The configs Coil's own `ImageDecoder` decoder takes: the others go to `BitmapFactory`. */
private val DECODED_CONFIGS = setOf(Bitmap.Config.ARGB_8888, Bitmap.Config.HARDWARE)

/**
 * A box is sized in whole pixels, so its shape can be a little wider than the one it is made for (a preview 230 px wide
 * is 498 px high, 0.4618 rather than 0.4615): 1% more columns are kept.
 */
private const val ROUNDING_MARGIN = 1.01

/**
 * The shape of a phone's screen that previews of a conversation take, 9 : 19.5, at least as tall as that: the widest
 * box a wallpaper is drawn in where it is wider than the window (a 20 : 9 phone's).
 */
const val PHONE_SCREEN_ASPECT_RATIO = 9f / 19.5f
