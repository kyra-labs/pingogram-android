package dev.kyralabs.pingogram.core.data.attachment

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Random

/**
 * [pictureThumbnail] on real decoders and encoders: upright, without metadata, small even at its worst. API 34:
 * Robolectric's newer runtimes need JDK 21 (`docs/TESTING.md`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidPictureThumbnailTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val processor = AndroidMediaProcessor()

    private fun Bitmap.saved(
        name: String,
        format: Bitmap.CompressFormat,
    ): File = folder.newFile(name).also { file -> file.outputStream().use { compress(format, 100, it) } }

    // The platform's ExifInterface, as the processor reads it.
    @Suppress("ExifInterface")
    private fun exif(path: String) = ExifInterface(path)

    private fun File.isJpeg() = readBytes().take(2) == listOf(0xFF.toByte(), 0xD8.toByte())

    @Test
    fun `the thumbnail of a turned photo is an upright JPEG without any of its EXIF tags`() {
        val bitmap = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, 400f, 400f, Paint().apply { color = Color.RED })
        }
        val source = bitmap.saved("turned.jpg", Bitmap.CompressFormat.JPEG)
        exif(source.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_MAKE, "Maker")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "52/1,31/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            saveAttributes()
        }
        assertEquals("Maker", exif(source.path).getAttribute(ExifInterface.TAG_MAKE))

        val made = processor.pictureThumbnail(source, "image/jpeg", folder.newFolder("upload"))

        assertNotNull(made)
        val file = File(made?.path.orEmpty())
        assertTrue(file.isJpeg())
        val decoded = BitmapFactory.decodeFile(file.path)
        assertEquals(listOf(160, 320), listOf(made?.width, made?.height))
        assertEquals(listOf(160, 320), listOf(decoded.width, decoded.height))
        // Turned clockwise, the left (red) half is on top.
        assertTrue(Color.red(decoded.getPixel(80, 40)) > 200)
        assertTrue(Color.blue(decoded.getPixel(80, 280)) > 200)
        val tags = exif(file.path)
        assertNull(tags.getAttribute(ExifInterface.TAG_MAKE))
        assertNull(tags.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertEquals(
            ExifInterface.ORIENTATION_UNDEFINED,
            tags.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED),
        )
    }

    @Test
    fun `the thumbnail of random noise at full size stays under 200,000 bytes`() {
        val random = Random(1)
        val pixels = IntArray(320 * 320) { random.nextInt() or Color.BLACK }
        val source =
            Bitmap
                .createBitmap(pixels, 320, 320, Bitmap.Config.ARGB_8888)
                .saved("noise.png", Bitmap.CompressFormat.PNG)

        val made = processor.pictureThumbnail(source, "image/png", folder.newFolder("upload"))

        assertNotNull(made)
        assertEquals(listOf(320, 320), listOf(made?.width, made?.height))
        val size = File(made?.path.orEmpty()).length()
        assertTrue("$size bytes", size in 1 until MAX_THUMBNAIL_BYTES)
    }

    @Test
    fun `a transparent PNG gets a JPEG thumbnail on white`() {
        val source =
            Bitmap
                .createBitmap(640, 320, Bitmap.Config.ARGB_8888)
                .saved("clear.png", Bitmap.CompressFormat.PNG)

        val made = processor.pictureThumbnail(source, "image/png", folder.newFolder("upload"))

        val file = File(made?.path.orEmpty())
        assertTrue(file.isJpeg())
        val decoded = BitmapFactory.decodeFile(file.path)
        assertEquals(listOf(320, 160), listOf(decoded.width, decoded.height))
        val pixel = decoded.getPixel(160, 80)
        assertTrue(Color.red(pixel) > 240 && Color.green(pixel) > 240 && Color.blue(pixel) > 240)
    }
}
