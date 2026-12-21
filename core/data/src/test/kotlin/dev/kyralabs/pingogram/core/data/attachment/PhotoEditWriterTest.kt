package dev.kyralabs.pingogram.core.data.attachment

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlin.math.abs

/**
 * [PhotoEditWriter] on real decoders (Robolectric's native graphics), on JPEGs made here: the crop decoded band by
 * band, turns, flips, strokes, no metadata, the size caps and the failures. API 34, as `AndroidMediaProcessorTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoEditWriterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val target get() = File(folder.root, "edited.jpg")

    /** A JPEG of 800 × 600 in four quarters, red and green on top, blue and yellow below; or [size] all white. */
    private fun jpeg(size: Int? = null): File {
        val bitmap = createBitmap(size ?: 800, size ?: 600).apply { eraseColor(Color.WHITE) }
        if (size == null) {
            val quarters = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
            quarters.forEachIndexed { i, color ->
                val (x, y) = i % 2 * 400f to i / 2 * 300f
                Canvas(bitmap).drawRect(x, y, x + 400, y + 300, Paint().apply { this.color = color })
            }
        }
        return folder.newFile().apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) } }
    }

    private suspend fun write(
        source: File,
        edit: PhotoEdit,
        maxSide: Int = 4096,
        writer: PhotoEditWriter = PhotoEditWriter(),
    ): Pair<EditedPhoto, Bitmap?> {
        val result = writer.write(source, AndroidMediaProcessor().imageInfo(source)!!, edit, maxSide, target)
        return result to BitmapFactory.decodeFile(target.path)
    }

    /** Which of the test's colours the pixel at [x], [y] is nearest to. */
    private fun Bitmap.seen(
        x: Int,
        y: Int,
    ): Int {
        val pixel = getPixel(x, y)
        val colours = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.WHITE)
        return colours.minBy { c ->
            abs(Color.red(c) - Color.red(pixel)) + abs(Color.green(c) - Color.green(pixel)) +
                abs(Color.blue(c) - Color.blue(pixel))
        }
    }

    /** What this bitmap's four quarters show, top left first, clockwise. */
    private fun Bitmap.quarters(): List<Int> =
        listOf(seen(width / 4, height / 4), seen(width * 3 / 4, height / 4)) +
            listOf(seen(width * 3 / 4, height * 3 / 4), seen(width / 4, height * 3 / 4))

    @Test
    fun `turns and flips move the quarters as the edit's matrix says`() =
        runTest {
            val (r, g) = Color.RED to Color.GREEN
            val (b, y) = Color.BLUE to Color.YELLOW
            val expected =
                mapOf(
                    PhotoEdit() to listOf(r, g, y, b),
                    PhotoEdit(quarterTurns = 1) to listOf(g, y, b, r),
                    PhotoEdit(quarterTurns = 2) to listOf(y, b, r, g),
                    PhotoEdit(quarterTurns = 3) to listOf(b, r, g, y),
                    PhotoEdit(flipped = true) to listOf(g, r, b, y),
                    PhotoEdit(quarterTurns = 1, flipped = true) to listOf(r, b, y, g),
                )
            for ((edit, quarters) in expected) {
                val (result, photo) = write(jpeg(), edit)
                val sideways = edit.quarterTurns % 2 == 1
                assertEquals(if (sideways) EditedPhoto.Written(600, 800) else EditedPhoto.Written(800, 600), result)
                assertEquals("$edit", quarters, photo!!.quarters())
            }
        }

    @Test
    fun `a crop keeps only its part of the photo, decoded band by band without seams`() =
        runTest {
            // The green quarter, in bands of 40 rows: every row of the output is still green.
            val green = PhotoEdit(crop = CropRect(0.5f, 0f, 1f, 0.5f))
            val (result, photo) = write(jpeg(), green, writer = PhotoEditWriter(bandPixels = 16_000))
            assertEquals(EditedPhoto.Written(400, 300), result)
            for (row in 0 until 300 step 3) assertEquals("row $row", Color.GREEN, photo!!.seen(200, row))
        }

    @Test
    fun `a photo turned by EXIF is edited upright`() =
        runTest {
            val turned = ExifInterface.ORIENTATION_ROTATE_90.toString()
            val source = jpeg().setExif(ExifInterface.TAG_ORIENTATION to turned)
            val (result, photo) = write(source, PhotoEdit(crop = CropRect(0f, 0f, 1f, 0.5f)))
            // Upright, the stored left (red over blue) is on top: blue on the left, red on the right.
            assertEquals(EditedPhoto.Written(600, 400), result)
            assertEquals(listOf(Color.BLUE, Color.RED), listOf(photo!!.seen(150, 200), photo.seen(450, 200)))
        }

    @Test
    fun `strokes are drawn where they were put, the marker at half strength`() =
        runTest {
            val pen = PhotoStroke(StrokeTool.Pen, Color.BLUE, 0.05f, floatArrayOf(0.1f, 0.25f, 0.9f, 0.25f))
            val marker = PhotoStroke(StrokeTool.Marker, Color.BLUE, 0.05f, floatArrayOf(0.1f, 0.75f, 0.9f, 0.75f))
            val (_, photo) = write(jpeg(400), PhotoEdit(quarterTurns = 2, strokes = persistentListOf(pen, marker)))
            // Turned half round: the pen's line is now three quarters down, the marker's a quarter.
            assertEquals(listOf(Color.BLUE, Color.WHITE), listOf(photo!!.seen(200, 300), photo.seen(200, 200)))
            val marked = photo.getPixel(200, 100)
            assertTrue(Color.red(marked) in 100..160 && Color.blue(marked) > 240)
        }

    @Test
    fun `the edited photo has no metadata at all`() =
        runTest {
            val source =
                jpeg().setExif(
                    ExifInterface.TAG_ORIENTATION to ExifInterface.ORIENTATION_ROTATE_180.toString(),
                    ExifInterface.TAG_GPS_LATITUDE to "52/1,31/1,0/1",
                    ExifInterface.TAG_MAKE to "Camera",
                )
            write(source, PhotoEdit(quarterTurns = 1))
            val exif = "Exif".toByteArray().asList()
            assertFalse(
                target
                    .readBytes()
                    .asList()
                    .windowed(exif.size)
                    .any { it == exif },
            )
            assertNull(ExifInterface(target.path).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        }

    @Test
    fun `the output's longer side stays within the cap and is never enlarged`() =
        runTest {
            assertEquals(EditedPhoto.Written(400, 300), write(jpeg(), PhotoEdit(flipped = true), maxSide = 400).first)
            assertEquals(EditedPhoto.Written(300, 400), write(jpeg(), PhotoEdit(quarterTurns = 3), maxSide = 400).first)
            val small = PhotoEdit(crop = CropRect(0f, 0f, 0.25f, 0.25f))
            assertEquals(EditedPhoto.Written(200, 150), write(jpeg(), small).first)
        }

    @Test
    fun `no memory for the output, or no place to write it, fails the edit`() =
        runTest {
            val noMemory = PhotoEditWriter(allocate = { _, _ -> throw OutOfMemoryError() })
            assertEquals(EditedPhoto.Failed, write(jpeg(), PhotoEdit(quarterTurns = 1), writer = noMemory).first)
            val info = ImageInfo(800, 600, Orientation.Normal)
            val nowhere = File(folder.root, "missing/edited.jpg")
            assertEquals(EditedPhoto.Failed, PhotoEditWriter().write(jpeg(), info, PhotoEdit(), 4096, nowhere))
            val broken = folder.newFile().apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)) }
            assertEquals(EditedPhoto.Unreadable, PhotoEditWriter().write(broken, info, PhotoEdit(), 4096, target))
        }

    @Test
    fun `an edit cancelled while it runs stops before decoding and writes nothing`() =
        runTest {
            val source = jpeg()
            var running: Job? = null
            val cancelling = PhotoEditWriter(allocate = { w, h -> createBitmap(w, h).also { running!!.cancel() } })
            val job =
                launch {
                    running = coroutineContext.job
                    write(source, PhotoEdit(quarterTurns = 1), writer = cancelling)
                }
            job.join()
            assertTrue(job.isCancelled)
            assertFalse(target.exists())
        }

    private fun File.setExif(vararg tags: Pair<String, String>): File {
        val exif = ExifInterface(path)
        tags.forEach { (tag, value) -> exif.setAttribute(tag, value) }
        exif.saveAttributes()
        return this
    }
}
