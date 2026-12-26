package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import org.junit.Assert.assertTrue
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.abs

// Pictures made in code for the region tests.

/** A [width] x [height] bitmap whose pixel at x, y is [colour] of it. */
internal fun picture(
    width: Int,
    height: Int,
    colour: (Int, Int) -> Int,
): Bitmap {
    val pixels = IntArray(width * height) { colour(it % width, it / width) }
    return createBitmap(width, height).apply { setPixels(pixels, 0, width, 0, 0, width, height) }
}

/** This bitmap compressed as [format] at the best quality. */
internal fun Bitmap.encoded(format: Bitmap.CompressFormat): ByteArray =
    ByteArrayOutputStream().also { compress(format, 100, it) }.toByteArray()

/** Asserts that no channel of [actual] is more than [off] from [expected]. */
internal fun assertNear(
    expected: Int,
    actual: Int,
    where: String,
    off: Int = 12,
) {
    val distance =
        maxOf(
            abs(Color.red(expected) - Color.red(actual)),
            abs(Color.green(expected) - Color.green(actual)),
            abs(Color.blue(expected) - Color.blue(actual)),
        )
    assertTrue("$where: ${Integer.toHexString(actual)} for ${Integer.toHexString(expected)}", distance <= off)
}

/** A PNG with 16 bits a channel, RGB, all mid grey: the platform's `compress` cannot write one. */
internal fun deepPng(
    width: Int,
    height: Int,
): ByteArray {
    val header =
        ByteArrayOutputStream().also {
            DataOutputStream(it).apply {
                writeInt(width)
                writeInt(height)
                write(byteArrayOf(16, 2, 0, 0, 0))
            }
        }
    val data = ByteArrayOutputStream()
    DeflaterOutputStream(data, Deflater()).use { out ->
        repeat(height) {
            out.write(0) // No filter.
            out.write(ByteArray(width * 6) { 0x80.toByte() })
        }
    }
    val signature = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
    return signature + pngChunk("IHDR", header.toByteArray()) + pngChunk("IDAT", data.toByteArray()) +
        pngChunk("IEND", ByteArray(0))
}

/** One PNG chunk: length, type, [data] and their checksum. */
internal fun pngChunk(
    type: String,
    data: ByteArray,
): ByteArray {
    val body = type.toByteArray(Charsets.US_ASCII) + data
    val crc = CRC32().apply { update(body) }
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).apply {
        writeInt(data.size)
        write(body)
        writeInt(crc.value.toInt())
    }
    return bytes.toByteArray()
}
