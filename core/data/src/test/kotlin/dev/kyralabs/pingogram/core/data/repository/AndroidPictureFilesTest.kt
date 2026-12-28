package dev.kyralabs.pingogram.core.data.repository

import android.graphics.Bitmap
import android.graphics.Color
import dev.kyralabs.pingogram.core.data.attachment.AndroidMediaProcessor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

/** [AndroidPictureFiles] on real decoders: which files read as pictures, and where they are read. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidPictureFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scheduler = TestCoroutineScheduler()

    private val files = AndroidPictureFiles(AndroidMediaProcessor(), UnconfinedTestDispatcher(scheduler))

    private fun file(
        name: String,
        bytes: ByteArray,
    ): File = folder.newFile(name).apply { writeBytes(bytes) }

    private fun encoded(format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        return ByteArrayOutputStream().also { bitmap.compress(format, 90, it) }.toByteArray()
    }

    /** A PNG whose header says [width] by [height], with no pixels: all a read of the bounds needs. */
    private fun pngHeader(
        width: Int,
        height: Int,
    ): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)

        fun chunk(
            type: String,
            data: ByteArray,
        ) {
            val body = type.toByteArray(Charsets.US_ASCII) + data
            out.writeInt(data.size)
            out.write(body)
            out.writeInt(CRC32().apply { update(body) }.value.toInt())
        }
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val header = ByteArrayOutputStream()
        DataOutputStream(header).apply {
            writeInt(width)
            writeInt(height)
            // Eight bits of RGB, the usual compression and filter, not interlaced.
            write(byteArrayOf(8, 2, 0, 0, 0))
        }
        chunk("IHDR", header.toByteArray())
        chunk("IDAT", ByteArray(0))
        chunk("IEND", ByteArray(0))
        return bytes.toByteArray()
    }

    private suspend fun isPicture(file: File) = files.isPicture(file.path)

    @Test
    fun `a JPEG and a PNG are pictures`() =
        runTest(scheduler) {
            assertTrue(isPicture(file("photo.jpg", encoded(Bitmap.CompressFormat.JPEG))))
            assertTrue(isPicture(file("shot.png", encoded(Bitmap.CompressFormat.PNG))))
        }

    @Test
    fun `a very long picture is a picture`() =
        runTest(scheduler) {
            assertTrue(isPicture(file("long.png", pngHeader(1440, 20_000))))
        }

    @Test
    fun `damaged, other, empty and missing files are not pictures`() =
        runTest(scheduler) {
            assertFalse(isPicture(file("cut.jpg", encoded(Bitmap.CompressFormat.JPEG).copyOf(10))))
            assertFalse(isPicture(file("noise.jpg", Random(7).nextBytes(4_096))))
            assertFalse(isPicture(file("notes.png", "not a picture".toByteArray())))
            assertFalse(isPicture(file("empty.jpg", ByteArray(0))))
            assertFalse(isPicture(File(folder.root, "missing.jpg")))
        }

    @Test
    fun `the file is read on the given dispatcher`() =
        runTest(scheduler) {
            val queued = ArrayDeque<Runnable>()
            val io =
                object : CoroutineDispatcher() {
                    override fun dispatch(
                        context: CoroutineContext,
                        block: Runnable,
                    ) {
                        queued += block
                    }
                }
            val later = AndroidPictureFiles(AndroidMediaProcessor(), io)
            val photo = file("photo.jpg", encoded(Bitmap.CompressFormat.JPEG))

            val read = async(start = CoroutineStart.UNDISPATCHED) { later.isPicture(photo.path) }
            runCurrent()
            assertFalse("read off the given dispatcher", read.isCompleted)
            while (queued.isNotEmpty()) queued.removeFirst().run()

            assertTrue(read.await())
        }
}
