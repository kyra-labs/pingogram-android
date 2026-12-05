package dev.kyralabs.pingogram.core.ui.wallpaper

import android.graphics.Bitmap
import android.graphics.Rect
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.FileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * What [WallpaperPhotoDecoder] keeps of a sharp photo: Coil's own decode, cut to the centre columns the widest box can
 * show, with the same pixels.
 */
@RunWith(RobolectricTestRunner::class)
class WallpaperPhotoDecoderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()
    private val loader = ImageLoader.Builder(context).serviceLoaderEnabled(false).build()

    @Test
    fun `a photo wider than a phone's screen keeps its centre columns, as many cut on each side`() {
        // A 1440 × 3120 window; the photos keep their height, the widest box's shape and 1% more columns.
        val expected =
            mapOf(
                (4000 to 3000) to Cut(4000, 3000, sampled = false, Rect(1300, 0, 2700, 3000)),
                (3000 to 4000) to Cut(2340, 3120, sampled = true, Rect(442, 0, 1898, 3120)),
                (2560 to 1440) to Cut(2560, 1440, sampled = false, Rect(944, 0, 1616, 1440)),
                (1920 to 1080) to Cut(1920, 1080, sampled = false, Rect(708, 0, 1212, 1080)),
            )
        for ((photo, cut) in expected) {
            assertEquals("$photo", cut, Cut(wallpaperDecode(photo.first, photo.second, PHONE)))
        }
    }

    @Test
    fun `a photo no wider than the widest box, or one in a landscape window, keeps all its columns`() {
        assertNull(wallpaperDecode(1000, 3000, PHONE).crop)
        assertNull(wallpaperDecode(4000, 3000, 3120 to 1440).crop)
    }

    @Test
    fun `a narrower window still keeps a phone-shaped preview's columns`() {
        // A 1080 × 2640 window is narrower than 9 : 19.5, whose preview shows 1219 columns of 2640 rows (the window's
        // shape, 1080): 1232 are kept.
        val crop = wallpaperDecode(4000, 2640, 1080 to 2640).crop!!
        assertEquals(1384 to 2616, crop.left to crop.right)
    }

    @Test
    fun `the decoded photo is the size of its cut`() =
        runTest {
            for ((width, height) in listOf(1920 to 1080, 3000 to 4000)) {
                val file = stripedPhoto(folder.root, width, height)
                val crop = wallpaperDecode(width, height, PHONE).crop!!

                val cut = decode(file, PHONE, WallpaperPhotoDecoder.Factory())

                assertEquals("$width × $height", crop.width() to crop.height(), cut.width to cut.height)
            }
        }

    @Test
    fun `the cut's pixels are those of Coil's decode of the whole photo`() =
        runTest {
            // Whole: the same pixels. Scaled down: ImageDecoder's scaler rounds a few columns a level apart.
            for ((photo, tolerance) in listOf((1920 to 1080) to 0, (3000 to 4000) to SCALED_TOLERANCE)) {
                val file = stripedPhoto(folder.root, photo.first, photo.second)
                val cut = decode(file, PHONE, WallpaperPhotoDecoder.Factory())
                val whole = decode(file, PHONE, factory = null)
                val left = (whole.width - cut.width) / 2

                var worst = 0
                for (x in 0 until cut.width) {
                    for (y in 0 until cut.height) {
                        worst = maxOf(worst, levelDifference(cut.getPixel(x, y), whole.getPixel(left + x, y)))
                    }
                }
                assertEquals("$photo", whole.height, cut.height)
                assertEquals("$photo differs by $worst", true, worst <= tolerance)
            }
        }

    @Test
    fun `a photo that is not a file is left to Coil's own decoder`() {
        val bytes = SourceFetchResult(ImageSource(Buffer(), FileSystem.SYSTEM), null, DataSource.MEMORY)
        val options = Options(context, coil3.size.Size(PHONE.first, PHONE.second))

        assertNull(WallpaperPhotoDecoder.Factory().create(bytes, options, loader))
    }

    /** [file] as the layer requests it at a [window]'s size, through [factory] or Coil's own decoder. */
    private suspend fun decode(
        file: File,
        window: Pair<Int, Int>,
        factory: WallpaperPhotoDecoder.Factory?,
    ): Bitmap {
        val request =
            ImageRequest
                .Builder(context)
                .data(file)
                .size(window.first, window.second)
                .scale(Scale.FILL)
                .precision(Precision.INEXACT)
                .allowHardware(false)
                .apply { factory?.let(::decoderFactory) }
                .build()
        return (loader.execute(request) as SuccessResult).image.toBitmap()
    }

    /** A [WallpaperDecode] that compares by value. */
    private data class Cut(
        val width: Int,
        val height: Int,
        val sampled: Boolean,
        val crop: Rect?,
    ) {
        constructor(decode: WallpaperDecode) : this(decode.width, decode.height, decode.sampled, decode.crop)
    }

    private companion object {
        val PHONE = 1440 to 3120
        const val SCALED_TOLERANCE = 2
    }
}
