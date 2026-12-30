package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Color
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.random.Random

/** [FileRegionSource] on real decoders (Robolectric's native graphics), on picture files made here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FileRegionSourceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun file(
        name: String,
        bytes: ByteArray,
    ): File = folder.newFile(name).apply { writeBytes(bytes) }

    /** A 600 x 1400 PNG in which every pixel says where it is. */
    private val pattern by lazy { picture(600, 1400) { x, y -> Color.rgb(x % 256, y % 256, (x / 256) * 40 + y / 256) } }

    private fun png(): File = file("pattern.png", pattern.encoded(Bitmap.CompressFormat.PNG))

    private fun open(
        file: File,
        orientation: Int = ExifInterface.ORIENTATION_NORMAL,
    ): FileRegionSource = requireNotNull(FileRegionSource.open(file.path, orientation)) { "not opened" }

    private fun FileRegionSource.part(
        rect: IntRect,
        sample: Int = 1,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888,
    ): Bitmap = requireNotNull(decode(rect, sample, config)) { "no part $rect" }

    /** 600 x 400 stored, in a 3 x 2 grid of flat colours, saved as a JPEG. */
    private fun jpeg(name: String): File =
        file(name, picture(600, 400) { x, y -> BLOCKS[y / 200 * 3 + x / 200] }.encoded(Bitmap.CompressFormat.JPEG))

    private fun turnedJpeg(orientation: Int): File =
        jpeg("turned$orientation.jpg").also { file ->
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
        }

    @Test
    fun `a picture has its own size`() {
        assertEquals(IntSize(600, 1400), open(png()).size)
    }

    @Test
    fun `a part read at every pixel is that part of the picture`() {
        val part = open(png()).part(IntRect(100, 500, 420, 812))

        assertEquals(320 to 312, part.width to part.height)
        repeat(312) { y ->
            repeat(320) { x -> assertEquals("$x,$y", pattern.getPixel(100 + x, 500 + y), part.getPixel(x, y)) }
        }
    }

    @Test
    fun `a part read at every second pixel is half the size`() {
        val part = open(png()).part(IntRect(100, 200, 300, 600), sample = 2)

        assertEquals(100 to 200, part.width to part.height)
        listOf(0 to 0, 50 to 100, 99 to 199).forEach { (x, y) ->
            // The decoded pixel stands for a 2 x 2 block of the picture.
            val pixel = part.getPixel(x, y)
            assertTrue("$x,$y", Color.red(pixel) - (100 + 2 * x) % 256 in 0..1)
            assertTrue("$x,$y", Color.green(pixel) - (200 + 2 * y) % 256 in 0..1)
        }
    }

    @Test
    fun `a decoded part never takes more than the plan counts, odd sizes included`() {
        val file = file("odd.png", picture(1081, 1027) { _, _ -> Color.RED }.encoded(Bitmap.CompressFormat.PNG))
        val source = open(file)
        listOf(1, 2, 4, 8).forEach { sample ->
            val tiles = (0..2).flatMap { row -> (0..2).map { RegionTile(sample, it, row) } }
            tiles.filter { it.rect(source.size).width > 0 && it.rect(source.size).height > 0 }.forEach { tile ->
                val part = source.part(tile.rect(source.size), sample)
                assertTrue(
                    "$tile ${part.width} x ${part.height}",
                    part.allocationByteCount <= tile.bytes(source.size, 4),
                )
            }
        }
    }

    @Test
    fun `the narrow squares at the picture's edge decode`() {
        val source = open(png())
        val last = RegionTile(sample = 1, column = 1, row = 2)

        val part = source.part(last.rect(source.size))

        assertEquals(88 to 376, part.width to part.height)
    }

    @Test
    fun `an opaque picture asked for in RGB_565 takes two bytes a pixel`() {
        val rgb = picture(600, 400) { x, _ -> BLOCKS[x / 200] }.apply { setHasAlpha(false) }
        listOf(jpeg("opaque.jpg"), file("rgb.png", rgb.encoded(Bitmap.CompressFormat.PNG))).forEach { file ->
            val part = open(file).part(IntRect(0, 0, 320, 200), config = Bitmap.Config.RGB_565)

            assertEquals(file.name, Bitmap.Config.RGB_565, part.config)
            assertEquals(file.name, 320 * 200 * 2, part.allocationByteCount)
        }
    }

    @Test
    fun `a PNG with an alpha channel counts as transparent though every pixel of it is opaque`() {
        val part = open(png()).part(IntRect(0, 0, 320, 200), config = Bitmap.Config.RGB_565)

        println("RGB_565 asked on an all-opaque RGBA PNG: ${part.config}, ${part.allocationByteCount} bytes")
        assertEquals(Bitmap.Config.ARGB_8888, part.config)
        assertEquals(320 * 200 * 4, part.allocationByteCount)
    }

    @Test
    fun `a turned RGB_565 part stays at two bytes a pixel`() {
        (2..8).forEach { orientation ->
            val source = open(jpeg("o$orientation.jpg"), orientation)

            val part = source.part(IntRect(0, 0, 300, 200), config = Bitmap.Config.RGB_565)

            assertEquals("$orientation", Bitmap.Config.RGB_565, part.config)
            assertEquals("$orientation", 300 * 200 * 2, part.allocationByteCount)
        }
    }

    @Test
    fun `a PNG with transparency asked for in RGB_565 comes back at four bytes a pixel`() {
        val clear = picture(100, 80) { x, _ -> if (x < 50) Color.TRANSPARENT else Color.RED }
        val source = open(file("clear.png", clear.encoded(Bitmap.CompressFormat.PNG)))

        val part = source.part(IntRect(0, 0, 100, 80), config = Bitmap.Config.RGB_565)

        println("RGB_565 asked on a transparent PNG: ${part.config}, ${part.allocationByteCount} bytes")
        assertEquals(Bitmap.Config.ARGB_8888, part.config)
        assertEquals(100 * 80 * 4, part.allocationByteCount)
        assertEquals(0, Color.alpha(part.getPixel(10, 10)))
    }

    @Test
    fun `a turned JPEG is measured and read as it shows`() {
        val source = open(turnedJpeg(ExifInterface.ORIENTATION_ROTATE_90), ExifInterface.ORIENTATION_ROTATE_90)

        assertEquals(IntSize(400, 600), source.size)
        // Turned a quarter clockwise, the stored rows "0 1 2 / 3 4 5" show as "3 0 / 4 1 / 5 2".
        val shown = listOf(3, 0, 4, 1, 5, 2)
        shown.forEachIndexed { i, block ->
            val (x, y) = i % 2 * 200 to i / 2 * 200
            val part = source.part(IntRect(x + 20, y + 40, x + 120, y + 100))
            assertEquals(100 to 60, part.width to part.height)
            assertNear(BLOCKS[block], part.getPixel(50, 30), "block at $x,$y")
        }
    }

    @Test
    fun `a JPEG of each orientation shows its corners where EXIF puts them`() {
        // Which stored block shows at the top left, top right, bottom left and bottom right.
        val corners =
            mapOf(
                1 to listOf(0, 2, 3, 5),
                2 to listOf(2, 0, 5, 3),
                3 to listOf(5, 3, 2, 0),
                4 to listOf(3, 5, 0, 2),
                5 to listOf(0, 3, 2, 5),
                6 to listOf(3, 0, 5, 2),
                7 to listOf(5, 2, 3, 0),
                8 to listOf(2, 5, 0, 3),
            )
        corners.forEach { (orientation, blocks) ->
            val source = open(turnedJpeg(orientation), orientation)
            val (w, h) = source.size
            assertEquals("$orientation", if (orientation > 4) 400 to 600 else 600 to 400, w to h)
            listOf(0 to 0, w - 40 to 0, 0 to h - 40, w - 40 to h - 40).forEachIndexed { i, (x, y) ->
                val part = source.part(IntRect(x, y, x + 40, y + 40))
                assertNear(BLOCKS[blocks[i]], part.getPixel(20, 20), "orientation $orientation, corner $i")
            }
        }
    }

    @Test
    fun `a WebP is read in parts`() {
        val red = picture(300, 200) { _, _ -> Color.RED }.encoded(Bitmap.CompressFormat.WEBP_LOSSLESS)

        val part = open(file("red.webp", red)).part(IntRect(10, 10, 60, 40))

        assertEquals(Color.RED, part.getPixel(25, 15))
    }

    @Test
    fun `a GIF and a BMP are not read in parts`() {
        listOf(file("one.gif", GIF), file("small.bmp", bmp(width = 8, height = 8))).forEach {
            // Real pictures, so they are refused for their format rather than as broken files.
            assertNotNull(it.name, BitmapFactory.decodeFile(it.path))

            assertNull(it.name, FileRegionSource.open(it.path, ExifInterface.ORIENTATION_NORMAL))
        }
    }

    @Test
    fun `a file that is no picture, or is missing, is not opened`() {
        val files =
            listOf(
                file("noise.jpg", Random(7).nextBytes(4096)),
                file("empty.png", ByteArray(0)),
                File(folder.root, "gone.png"),
            )
        files.forEach { assertNull(it.name, FileRegionSource.open(it.path, ExifInterface.ORIENTATION_NORMAL)) }
    }

    @Test
    fun `a picture still reads after its file was deleted`() {
        val file = png()
        val source = open(file)
        val rect = IntRect(0, 0, source.size.width, source.size.height / 2)
        val before = requireNotNull(source.decode(rect, 1, Bitmap.Config.ARGB_8888))

        assertTrue(file.delete())
        val after = requireNotNull(source.decode(rect, 1, Bitmap.Config.ARGB_8888))

        assertTrue("another picture once the file is gone", before.sameAs(after))
        source.close()
    }

    @Test
    fun `a PNG cut short does not crash`() {
        val bytes = pattern.encoded(Bitmap.CompressFormat.PNG)
        val file = file("cut.png", bytes.copyOf(bytes.size / 4))
        val source = FileRegionSource.open(file.path, ExifInterface.ORIENTATION_NORMAL)

        source?.decode(IntRect(0, 1000, 512, 1400), sample = 1, config = Bitmap.Config.ARGB_8888)
        source?.close()
    }

    @Test
    fun `a part outside the picture is no bitmap`() {
        val source = open(png())

        assertNull(source.decode(IntRect(600, 0, 700, 100), 1, Bitmap.Config.ARGB_8888))
        assertNull(source.decode(IntRect(0, 1500, 100, 1600), 2, Bitmap.Config.ARGB_8888))
    }

    @Test
    fun `a closed source reads nothing, lets the decoder go and closes twice`() {
        val source = open(png())
        source.close()
        source.close()

        assertTrue(source.decoder().isRecycled)
        assertNull(source.decode(IntRect(0, 0, 100, 100), 1, Bitmap.Config.ARGB_8888))
    }

    private fun FileRegionSource.field(name: String): Any =
        FileRegionSource::class.java.getDeclaredField(name).let {
            it.isAccessible = true
            requireNotNull(it.get(this))
        }

    private fun FileRegionSource.decoder() = field("decoder") as BitmapRegionDecoder

    private fun FileRegionSource.lock() = field("lock") as ReentrantLock

    @Test
    fun `close does not wait while the decoder is held`() {
        val source = open(png())
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder =
            thread {
                source.lock().withLock {
                    held.countDown()
                    release.await()
                }
            }
        assertTrue(held.await(WAIT_SECONDS, TimeUnit.SECONDS))

        val closer = thread { source.close() }
        closer.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS))

        assertFalse("close waited", closer.isAlive)
        release.countDown()
        holder.join()
        assertNull(source.decode(IntRect(0, 0, 10, 10), 1, Bitmap.Config.ARGB_8888))
    }

    @Test
    fun `closed during a real decode, close returns first and the decode lets the decoder go`() {
        val noise = Random(3)
        val big = picture(3000, 3000) { _, _ -> noise.nextInt() or Color.BLACK }
        val source = open(file("big.png", big.encoded(Bitmap.CompressFormat.PNG)))
        val result = AtomicReference<Bitmap?>()
        val decoding = thread { result.set(source.decode(IntRect(0, 0, 3000, 3000), 1, Bitmap.Config.ARGB_8888)) }
        // Not once the lock is taken: the decode reads whether the source is closed only after that.
        while (decoding.stackTrace.none { it.methodName == "decodeRegion" } && decoding.isAlive) Thread.onSpinWait()

        source.close()
        val stillDecoding = source.lock().isLocked
        decoding.join()

        assertTrue("the decode had ended before close returned", stillDecoding)
        assertTrue(source.decoder().isRecycled)
        assertEquals(3000, result.get()?.width)
    }

    /** A 24-bit uncompressed BMP, all grey; [width] a multiple of four, so rows need no padding. */
    private fun bmp(
        width: Int,
        height: Int,
    ): ByteArray {
        val data = width * height * 3
        return ByteBuffer
            .allocate(54 + data)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                put('B'.code.toByte()).put('M'.code.toByte())
                putInt(54 + data).putInt(0).putInt(54)
                putInt(40)
                    .putInt(width)
                    .putInt(height)
                    .putShort(1)
                    .putShort(24)
                putInt(0)
                    .putInt(data)
                    .putInt(2835)
                    .putInt(2835)
                    .putInt(0)
                    .putInt(0)
                put(ByteArray(data) { 0x80.toByte() })
            }.array()
    }

    private companion object {
        val BLOCKS = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.WHITE, Color.BLACK)
        const val WAIT_SECONDS = 10L

        /** A one-pixel GIF89a. */
        val GIF =
            (
                "47494638396101000100800000000000ffffff21f90400000000002c00000000" +
                    "010001000002024401003b"
            ).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
