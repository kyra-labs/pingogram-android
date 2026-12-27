package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import coil3.size.Scale
import coil3.toBitmap
import dev.kyralabs.pingogram.feature.media.ui.zoom.readPictureOrientation
import dev.kyralabs.pingogram.feature.media.ui.zoom.readPictureSize
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A file with an EXIF quarter turn: the size the viewer reads, what Coil shows at rest and what the regions decode
 * must agree. Coil decodes with `BitmapFactory` below Android 10 and `ImageDecoder` from there on.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExifAgreementTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()

    @Test
    @Config(sdk = [28])
    fun `a turned JPEG agrees on Android 9`() = agree("jpg", jpeg())

    @Test
    @Config(sdk = [34])
    fun `a turned JPEG agrees on Android 14`() = agree("jpg", jpeg())

    @Test
    @Config(sdk = [28])
    fun `a turned PNG agrees on Android 9`() = agree("png", png())

    @Test
    @Config(sdk = [34])
    fun `a turned PNG agrees on Android 14`() = agree("png", png())

    @Test
    @Config(sdk = [28])
    fun `a turned WebP agrees on Android 9`() = agree("webp", webp())

    @Test
    @Config(sdk = [29])
    fun `a turned WebP agrees on Android 10`() = agree("webp", webp())

    @Test
    @Config(sdk = [34])
    fun `a turned WebP agrees on Android 14`() = agree("webp", webp())

    /** A picture's size and the colours at the middles of its quarters: top left, top right, bottom left and right. */
    private data class Seen(
        val width: Int,
        val height: Int,
        val quarters: List<String>,
    )

    private fun name(pixel: Int): String =
        NAMES.entries
            .minBy { (colour, _) ->
                val red = Color.red(colour) - Color.red(pixel)
                val green = Color.green(colour) - Color.green(pixel)
                val blue = Color.blue(colour) - Color.blue(pixel)
                red * red + green * green + blue * blue
            }.value

    private fun seen(bitmap: Bitmap): Seen {
        val (w, h) = bitmap.width to bitmap.height
        val middles = listOf(w / 4 to h / 4, 3 * w / 4 to h / 4, w / 4 to 3 * h / 4, 3 * w / 4 to 3 * h / 4)
        return Seen(w, h, middles.map { (x, y) -> name(bitmap.getPixel(x, y)) })
    }

    private fun agree(
        extension: String,
        bytes: ByteArray,
    ) = runTest {
        val file = File(folder.root, "turned.$extension").apply { writeBytes(bytes) }
        val size = readPictureSize(file.path)
        val exif = readPictureOrientation(file.path)
        val rest = seen(coil(file, size))
        val source = requireNotNull(FileRegionSource.open(file.path, exif))
        val whole = IntRect(0, 0, source.size.width, source.size.height)
        val region = seen(requireNotNull(source.decode(whole, 1, Bitmap.Config.ARGB_8888)))
        val regionSize = source.size
        source.close()

        val report = "EXIF $extension: orientation read $exif, size $size, Coil $rest, regions $regionSize $region"
        println(report)
        assertEquals("size against Coil: $report", size, IntSize(rest.width, rest.height))
        assertEquals("size against regions: $report", size, regionSize)
        assertEquals("Coil against regions: $report", rest, region)
    }

    /** [file] as `ViewerImage` asks for it: at the picture's size, filling its box. */
    private suspend fun coil(
        file: File,
        size: IntSize,
    ): Bitmap {
        val loader = ImageLoader.Builder(context).serviceLoaderEnabled(false).build()
        val request =
            ImageRequest
                .Builder(context)
                .data(file)
                .size(size.width, size.height)
                .scale(Scale.FILL)
                .allowHardware(false)
                .build()
        return (loader.execute(request) as SuccessResult).image.toBitmap()
    }

    /** 40 x 20 as stored: red and green on top, blue and yellow below. */
    private fun quarters(): Bitmap =
        picture(40, 20) { x, y ->
            val colours = NAMES.keys.toList()
            colours[y / 10 * 2 + x / 20]
        }

    /** A TIFF block with the one tag Orientation = ROTATE_90. */
    private fun tiff(): ByteArray =
        ByteBuffer
            .allocate(26)
            .put("MM".toByteArray())
            .putShort(42)
            .putInt(8)
            .putShort(1)
            .putShort(0x0112)
            .putShort(3)
            .putInt(1)
            .putShort(ExifInterface.ORIENTATION_ROTATE_90.toShort())
            .putShort(0)
            .putInt(0)
            .array()

    /** The EXIF in an APP1 segment right after the start of the image. */
    private fun jpeg(): ByteArray {
        val plain = quarters().encoded(Bitmap.CompressFormat.JPEG)
        val body = "Exif\u0000\u0000".toByteArray() + tiff()
        val marker = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (body.size + 2).toByte())
        return plain.copyOfRange(0, 2) + marker + body + plain.copyOfRange(2, plain.size)
    }

    /** The EXIF in an `eXIf` chunk after the header chunk, which ends at byte 33. */
    private fun png(): ByteArray {
        val plain = quarters().encoded(Bitmap.CompressFormat.PNG)
        return plain.copyOfRange(0, 33) + pngChunk("eXIf", tiff()) + plain.copyOfRange(33, plain.size)
    }

    /** The extended layout: a `VP8X` chunk announcing EXIF, the image's own chunk, then the `EXIF` chunk. */
    private fun webp(): ByteArray {
        val plain = quarters().encoded(webpFormat())
        var at = 12
        var image = ByteArray(0)
        while (at + 8 <= plain.size) {
            val type = String(plain, at, 4)
            val length = ByteBuffer.wrap(plain, at + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val end = at + 8 + length + length % 2
            if (type != "VP8X") image += plain.copyOfRange(at, minOf(end, plain.size))
            at = end
        }
        // Flags: EXIF present. Canvas width and height less one, three bytes each.
        val header = byteArrayOf(0x08, 0, 0, 0, 39, 0, 0, 19, 0, 0)
        val body = "WEBP".toByteArray() + riffChunk("VP8X", header) + image + riffChunk("EXIF", tiff())
        return riffChunk("RIFF", body)
    }

    /** The lossless format is named from Android 11 only; before, the one WebP format. */
    @Suppress("DEPRECATION") // The only WebP format Android 9 has.
    private fun webpFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSLESS
        } else {
            Bitmap.CompressFormat.WEBP
        }

    private fun riffChunk(
        type: String,
        data: ByteArray,
    ): ByteArray {
        val length =
            ByteBuffer
                .allocate(4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(data.size)
                .array()
        return type.toByteArray() + length + data + ByteArray(data.size % 2)
    }

    private companion object {
        val NAMES =
            linkedMapOf(
                Color.RED to "red",
                Color.GREEN to "green",
                Color.BLUE to "blue",
                Color.YELLOW to "yellow",
            )
    }
}
