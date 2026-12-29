package dev.kyralabs.pingogram.feature.media.ui.zoom

import android.graphics.Bitmap
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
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
            assertNull(sizes.known(FILE, PATH))

            val first = async { sizes.of(FILE, PATH) }
            runCurrent()
            assertEquals("read on the caller", 0, reads)
            reading.runAll()

            assertEquals(IntSize(30, 400), first.await())
            assertEquals(IntSize(30, 400), sizes.known(FILE, PATH))
            assertEquals(IntSize(30, 400), sizes.of(FILE, PATH))
            assertEquals(1, reads)
        }

    @Test
    fun `two that ask for a file at the same time read it once`() =
        runTest {
            val reading = QueuedDispatcher()
            var reads = 0
            val sizes =
                PictureSizes(reading) {
                    reads++
                    IntSize(30, 400)
                }

            val first = async { sizes.of(FILE, PATH) }
            val second = async { sizes.of(FILE, PATH) }
            runCurrent()
            reading.runAll()

            assertEquals(IntSize(30, 400), first.await())
            assertEquals(IntSize(30, 400), second.await())
            assertEquals(1, reads)
        }

    @Test
    fun `another file under the same path is read again`() =
        runTest {
            var real = IntSize(30, 400)
            val sizes = PictureSizes(StandardTestDispatcher(testScheduler)) { real }
            assertEquals(IntSize(30, 400), sizes.of(FILE, PATH))

            real = IntSize(400, 30)

            assertNull(sizes.known(FILE + 1, PATH))
            assertEquals(IntSize(400, 30), sizes.of(FILE + 1, PATH))
            assertEquals(IntSize(400, 30), sizes.known(FILE + 1, PATH))
        }

    @Test
    fun `a failed read is not kept, so the file is read again`() =
        runTest {
            var real = IntSize.Zero
            var reads = 0
            val sizes =
                PictureSizes(StandardTestDispatcher(testScheduler)) {
                    reads++
                    real
                }
            assertEquals(IntSize.Zero, sizes.of(FILE, PATH))
            assertNull(sizes.known(FILE, PATH))

            real = IntSize(30, 400)

            assertEquals(IntSize(30, 400), sizes.of(FILE, PATH))
            assertEquals(IntSize(30, 400), sizes.known(FILE, PATH))
            assertEquals(2, reads)
        }

    @Test
    fun `a file whose orientation can't be read keeps the size its header gives`() {
        val path = picture(400, 300, Bitmap.CompressFormat.JPEG).path
        val failures = listOf(IllegalArgumentException(), RuntimeException(), IOException())

        failures.forEach { failure ->
            val size = readPictureSize(path) { throw failure }

            assertEquals(failure.javaClass.simpleName, IntSize(400, 300), size)
        }
    }

    @Test
    fun `a damaged file is not turned, read by the real reader`() {
        val unturned = setOf(ExifInterface.ORIENTATION_UNDEFINED, ExifInterface.ORIENTATION_NORMAL)
        val jpeg = picture(400, 300, Bitmap.CompressFormat.JPEG).readBytes()
        val heif = byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + ByteArray(4) + "mif1heic".toByteArray()
        val damaged =
            mapOf(
                "cut.jpg" to jpeg.copyOf(jpeg.size / 3),
                "noise.jpg" to jpeg.copyOf(2) + ByteArray(600) { (it * 31).toByte() },
                "cut.heic" to heif + ByteArray(40) { 0x7F },
                "empty.webp" to ByteArray(0),
            )

        damaged.forEach { (name, bytes) ->
            val path = File(folder.root, name).apply { writeBytes(bytes) }.path
            TURNED.forEach { type ->
                val turned = shownOrientation(type) { readExifOrientation(path) }

                assertTrue("$name as $type: $turned", turned in unturned)
                assertEquals(IntSize(400, 300), orientedSize(400, 300, turned))
            }
            readPictureSize(path)
        }
        val missing = shownOrientation("image/jpeg") { readExifOrientation("/none.jpg") }
        assertEquals(ExifInterface.ORIENTATION_NORMAL, missing)
    }

    @Test
    fun `the size is turned as the orientation reader says`() {
        val path = picture(400, 300, Bitmap.CompressFormat.JPEG).path

        assertEquals(IntSize(300, 400), readPictureSize(path) { ExifInterface.ORIENTATION_ROTATE_90 })
        assertEquals(
            ExifInterface.ORIENTATION_ROTATE_90,
            readPictureOrientation(path) { ExifInterface.ORIENTATION_ROTATE_90 },
        )
    }

    @Test
    fun `a PNG is never turned, and its orientation is not read`() {
        val path = picture(400, 300, Bitmap.CompressFormat.PNG).path
        var asked = 0
        val quarterTurn = { _: String -> ExifInterface.ORIENTATION_ROTATE_90.also { asked++ } }

        assertEquals(IntSize(400, 300), readPictureSize(path, quarterTurn))
        assertEquals(ExifInterface.ORIENTATION_NORMAL, readPictureOrientation(path, quarterTurn))
        assertEquals(0, asked)
    }

    @Test
    fun `only the formats the image loader turns are turned`() {
        val kept = listOf("image/png", "image/gif", "image/bmp", "image/x-ms-bmp", null)

        TURNED.forEach {
            assertEquals(
                it,
                ExifInterface.ORIENTATION_ROTATE_90,
                shownOrientation(it) { ExifInterface.ORIENTATION_ROTATE_90 },
            )
        }
        kept.forEach {
            assertEquals(
                it,
                ExifInterface.ORIENTATION_NORMAL,
                shownOrientation(it) { ExifInterface.ORIENTATION_ROTATE_90 },
            )
        }
    }

    /** A [PictureSizes] that read [FILE] as [size]. */
    private suspend fun TestScope.sizesThatRead(size: IntSize): PictureSizes =
        PictureSizes(StandardTestDispatcher(testScheduler)) { size }.also { it.of(FILE, PATH) }

    @Test
    fun `a picture decoded smaller in the shape read is shown as read, rounded sides included`() =
        runTest {
            val sizes = sizesThatRead(IntSize(1080, 12_000))

            listOf(IntSize(212, 2340), IntSize(211, 2340)).forEach {
                sizes.decoded(FILE, it)

                assertNull("$it", sizes.shapeAtRest(FILE))
            }
        }

    @Test
    fun `a picture decoded turned shows in the decoded shape`() =
        runTest {
            val sizes = sizesThatRead(IntSize(400, 300))

            listOf(IntSize(300, 400), IntSize(150, 200)).forEach {
                sizes.decoded(FILE, it)

                assertEquals(it, sizes.shapeAtRest(FILE))
            }
        }

    @Test
    fun `decoded before or after the read, the shapes are compared the same`() =
        runTest {
            val cases = mapOf(IntSize(300, 400) to IntSize(300, 400), IntSize(200, 150) to null)

            cases.forEach { (shown, expected) ->
                val decodedFirst = PictureSizes(StandardTestDispatcher(testScheduler)) { IntSize(400, 300) }
                decodedFirst.decoded(FILE, shown)
                assertNull("nothing read yet", decodedFirst.shapeAtRest(FILE))
                decodedFirst.of(FILE, PATH)
                val readFirst = sizesThatRead(IntSize(400, 300))
                readFirst.decoded(FILE, shown)

                assertEquals("decoded first, $shown", expected, decodedFirst.shapeAtRest(FILE))
                assertEquals("read first, $shown", expected, readFirst.shapeAtRest(FILE))
            }
        }

    @Test
    fun `a file never read or that failed to read has no other shape`() =
        runTest {
            val neverRead = PictureSizes(StandardTestDispatcher(testScheduler)) { IntSize(400, 300) }
            neverRead.decoded(FILE, IntSize(300, 400))
            val failedBefore = sizesThatRead(IntSize.Zero)
            failedBefore.decoded(FILE, IntSize(300, 400))
            val failedAfter = PictureSizes(StandardTestDispatcher(testScheduler)) { IntSize.Zero }
            failedAfter.decoded(FILE, IntSize(300, 400))
            failedAfter.of(FILE, PATH)

            assertNull(neverRead.shapeAtRest(FILE))
            assertNull(failedBefore.shapeAtRest(FILE))
            assertNull(failedAfter.shapeAtRest(FILE))
        }

    @Test
    fun `decoded again in the shape read, a picture is shown as read again`() =
        runTest {
            val sizes = sizesThatRead(IntSize(400, 300))
            sizes.decoded(FILE, IntSize(300, 400))

            sizes.decoded(FILE, IntSize(400, 300))

            assertNull(sizes.shapeAtRest(FILE))
        }

    @Test
    fun `a picture turned in one file leaves another file's shape as read`() =
        runTest {
            val sizes = sizesThatRead(IntSize(400, 300))
            sizes.of(FILE + 1, PATH)

            sizes.decoded(FILE, IntSize(300, 400))

            assertEquals(IntSize(300, 400), sizes.shapeAtRest(FILE))
            assertNull(sizes.shapeAtRest(FILE + 1))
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
        const val FILE = 9
        val TURNED = listOf("image/jpeg", "image/webp", "image/heic", "image/heif")
    }
}
