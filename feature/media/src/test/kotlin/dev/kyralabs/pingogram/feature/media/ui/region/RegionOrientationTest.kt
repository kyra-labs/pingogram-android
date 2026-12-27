package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.feature.media.ui.zoom.orientedSize
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The turns EXIF asks for, against a hand-written table of where the pixels of a 3 x 2 picture land. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionOrientationTest {
    /** A picture of [rows] of letters, each letter its own colour. */
    private fun lettered(vararg rows: String): Bitmap {
        val bitmap = createBitmap(rows.first().length, rows.size)
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, c -> bitmap.setPixel(x, y, colour(c - 'a')) } }
        return bitmap
    }

    private fun colour(index: Int): Int = Color.rgb(index * 9 + 20, 255 - index * 7, index * 5)

    /** Every pixel unique. */
    private fun stored(): Bitmap {
        val bitmap = createBitmap(6, 4)
        repeat(4) { y -> repeat(6) { x -> bitmap.setPixel(x, y, colour(y * 6 + x)) } }
        return bitmap
    }

    private fun Bitmap.pixels(rect: IntRect = IntRect(0, 0, width, height)): List<Int> =
        (rect.top until rect.bottom).flatMap { y -> (rect.left until rect.right).map { x -> getPixel(x, y) } }

    private fun Bitmap.crop(rect: IntRect): Bitmap {
        val part = createBitmap(rect.width, rect.height)
        repeat(rect.height) { y ->
            repeat(rect.width) { x -> part.setPixel(x, y, getPixel(rect.left + x, rect.top + y)) }
        }
        return part
    }

    @Test
    fun `each orientation turns the stored pixels as EXIF defines it`() {
        TABLE.forEach { (orientation, rows) ->
            val expected = lettered(*rows.toTypedArray())
            val turned = lettered("abc", "def").oriented(orientation)

            assertEquals("size of $orientation", expected.width to expected.height, turned.width to turned.height)
            assertEquals("pixels of $orientation", expected.pixels(), turned.pixels())
        }
    }

    @Test
    fun `the sides swap for the quarter turns only`() {
        TABLE.forEach { (orientation, rows) ->
            val size = orientedSize(3, 2, orientation)

            assertEquals("$orientation", IntSize(rows.first().length, rows.size), size)
        }
    }

    @Test
    fun `an orientation EXIF does not define changes nothing`() {
        listOf(0, 9).forEach {
            val rect = IntRect(1, 0, 3, 2)

            assertEquals(IntSize(3, 2), orientedSize(3, 2, it))
            assertEquals(rect, storedRect(rect, IntSize(3, 2), it))
            assertEquals(lettered("abc", "def").pixels(), lettered("abc", "def").oriented(it).pixels())
        }
    }

    @Test
    fun `any rectangle of the shown picture is found in the stored pixels`() {
        TABLE.keys.forEach { orientation ->
            val shown = stored().oriented(orientation)
            rects(shown.width, shown.height).forEach { rect ->
                val part = storedRect(rect, IntSize(shown.width, shown.height), orientation)
                val read = stored().crop(part).oriented(orientation)

                val case = "$rect of orientation $orientation, stored $part"
                assertEquals(case, rect.width to rect.height, read.width to read.height)
                assertEquals(case, shown.pixels(rect), read.pixels())
            }
        }
    }

    private fun rects(
        width: Int,
        height: Int,
    ): List<IntRect> =
        (0 until width).flatMap { left ->
            (left + 1..width).flatMap { right ->
                (0 until height).flatMap { top -> (top + 1..height).map { IntRect(left, top, right, it) } }
            }
        }

    private companion object {
        /** What the stored "abc" over "def" shows as under each EXIF orientation, 1 to 8. */
        val TABLE =
            mapOf(
                1 to listOf("abc", "def"),
                2 to listOf("cba", "fed"),
                3 to listOf("fed", "cba"),
                4 to listOf("def", "abc"),
                5 to listOf("ad", "be", "cf"),
                6 to listOf("da", "eb", "fc"),
                7 to listOf("fc", "eb", "da"),
                8 to listOf("cf", "be", "ad"),
            )
    }
}
