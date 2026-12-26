package dev.kyralabs.pingogram.feature.media.ui.zoom

import android.graphics.Bitmap
import android.media.ExifInterface
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

/** [PictureSizes] on real decoders (Robolectric's native graphics), on pictures made here. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoroutinesApi::class)
class PictureSizesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun picture(
        width: Int,
        height: Int,
        format: Bitmap.CompressFormat,
    ): File {
        val bitmap = createBitmap(width, height)
        return folder.newFile().apply { outputStream().use { bitmap.compress(format, 100, it) } }
    }

    private fun turnedJpeg(orientation: Int): File {
        val file = picture(400, 300, Bitmap.CompressFormat.JPEG)
        val exif = ExifInterface(file.path)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
        exif.saveAttributes()
        return file
    }

    @Test
    fun `only a quarter turn swaps the sides, whichever way it is mirrored`() {
        val asStored = IntSize(400, 300)
        val turned = IntSize(300, 400)
        val expected =
            mapOf(
                ExifInterface.ORIENTATION_NORMAL to asStored,
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL to asStored,
                ExifInterface.ORIENTATION_ROTATE_180 to asStored,
                ExifInterface.ORIENTATION_FLIP_VERTICAL to asStored,
                ExifInterface.ORIENTATION_TRANSPOSE to turned,
                ExifInterface.ORIENTATION_ROTATE_90 to turned,
                ExifInterface.ORIENTATION_TRANSVERSE to turned,
                ExifInterface.ORIENTATION_ROTATE_270 to turned,
            )
        assertEquals((1..8).toList(), expected.keys.sorted())
        expected.forEach { (orientation, size) ->
            assertEquals("orientation $orientation", size, orientedSize(400, 300, orientation))
        }
    }

    @Test
    fun `a picture's size is read from its file`() {
        assertEquals(IntSize(30, 400), readPictureSize(picture(30, 400, Bitmap.CompressFormat.PNG).path))
        assertEquals(IntSize(400, 300), readPictureSize(picture(400, 300, Bitmap.CompressFormat.JPEG).path))
    }

    @Test
    fun `a JPEG's size is turned as its EXIF orientation says`() {
        val quarter = turnedJpeg(ExifInterface.ORIENTATION_ROTATE_90)
        val half = turnedJpeg(ExifInterface.ORIENTATION_ROTATE_180)

        assertEquals(IntSize(300, 400), readPictureSize(quarter.path))
        assertEquals(IntSize(400, 300), readPictureSize(half.path))
    }

    @Test
    fun `a damaged or missing file has no size`() {
        val damaged = folder.newFile().apply { writeBytes(Random(1).nextBytes(4_096)) }

        assertEquals(IntSize.Zero, readPictureSize(damaged.path))
        assertEquals(IntSize.Zero, readPictureSize(File(folder.root, "missing.png").path))
    }

    @Test
    fun `a file is read once, off the caller's thread, and then known`() =
        runTest {
            val reading = QueuedDispatcher()
            var reads = 0
            val sizes =
                PictureSizes(reading) {
                    reads++
                    IntSize(30, 400)
                }
            assertNull(sizes.known(PATH))

            val first = async { sizes.of(PATH) }
            runCurrent()
            assertEquals("read on the caller", 0, reads)
            reading.runAll()

            assertEquals(IntSize(30, 400), first.await())
            assertEquals(IntSize(30, 400), sizes.known(PATH))
            assertEquals(IntSize(30, 400), sizes.of(PATH))
            assertEquals(1, reads)
        }

    /** Holds what it is given until [runAll], so a test sees what waits for it. */
    private class QueuedDispatcher : CoroutineDispatcher() {
        private val queued = ArrayDeque<Runnable>()

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            queued.addLast(block)
        }

        fun runAll() {
            while (queued.isNotEmpty()) queued.removeFirst().run()
        }
    }

    private companion object {
        const val PATH = "picture"
    }
}
