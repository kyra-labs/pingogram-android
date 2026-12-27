package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How [RegionTiles] keeps a decoded square: as a copy in graphics memory, or as it was decoded where none is made. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionTilesHardwareTest {
    private val source = FakeRegionSource()
    private val decoding = SteppedDispatcher()
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)

    /** The software squares handed to the copy step, and what it gave for each: a stand-in of one pixel. */
    private val copied = mutableListOf<Bitmap>()
    private val copies = mutableListOf<Bitmap>()

    private fun copying(square: Bitmap): Bitmap {
        copied += square
        return createBitmap(1, 1).also { copies += it }
    }

    private fun tiles(
        from: FakeRegionSource = source,
        budget: Long = REGION_BUDGET,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888,
        hardware: (Bitmap) -> Bitmap? = ::copying,
    ) = RegionTiles(from, scope, decoding, budget, config, hardware)

    private fun row(row: Int) = (0..2).map { RegionTile(1, it, row) }

    private fun RegionTiles.bitmaps() = shown.values.map { it.asAndroidBitmap() }

    @Test
    fun `a square is shown as its copy, and the software square is recycled after the copy`() {
        val tiles = tiles()

        tiles.want(row(0))
        decoding.runAll()

        assertEquals(3, copied.size)
        assertTrue("a software square is still held", copied.all { it.isRecycled })
        assertTrue("the read is still held", source.given.single().isRecycled)
        assertEquals(copies.toSet(), tiles.bitmaps().toSet())
        assertTrue(tiles.bitmaps().none { it.isRecycled })
    }

    @Test
    fun `a read of one square is copied and recycled too, and its copy is what shows`() {
        val tiles = tiles()
        val one = RegionTile(1, 0, 5)

        tiles.want(listOf(one))
        decoding.runAll()

        assertSame(source.given.single(), copied.single())
        assertTrue(source.given.single().isRecycled)
        assertSame(copies.single(), tiles.shown.getValue(one).asAndroidBitmap())
        assertFalse(copies.single().isRecycled)
    }

    @Test
    fun `where no copy can be made the software square is kept, unrecycled`() {
        val tiles = tiles(hardware = { null })

        tiles.want(row(0))
        decoding.runAll()

        assertEquals(3, tiles.shown.size)
        assertTrue(tiles.bitmaps().none { it.isRecycled })
        assertEquals(TILE_SIDE, tiles.bitmaps().maxOf { it.width })
    }

    @Test
    fun `where no copy can be made a read of one square is that square, not recycled while it shows`() {
        val tiles = tiles(hardware = { null })
        val one = RegionTile(1, 0, 5)

        tiles.want(listOf(one))
        decoding.runAll()

        assertSame(source.given.single(), tiles.shown.getValue(one).asAndroidBitmap())
        assertFalse(source.given.single().isRecycled)
    }

    @Test
    fun `the budget counts the bytes that were decoded, the same with a copy and without`() {
        val cases =
            listOf(
                "four bytes" to { FakeRegionSource() to Bitmap.Config.ARGB_8888 },
                "RGB_565" to { FakeRegionSource() to Bitmap.Config.RGB_565 },
                "transparency on a low-RAM phone" to { FakeRegionSource(opaque = false) to Bitmap.Config.RGB_565 },
            )
        cases.forEach { (name, case) ->
            val counted =
                listOf<(Bitmap) -> Bitmap?>(::copying, { null }).map { hardware ->
                    val (from, config) = case()
                    val tiles = tiles(from, config = config, hardware = hardware)
                    tiles.want(row(0) + row(1))
                    decoding.runAll()
                    tiles.bytes to tiles.bytesPerPixel
                }
            assertEquals(name, counted[1], counted[0])
            // Two rows of the picture's width, at what a pixel of the read takes.
            assertEquals(name, 2L * ROW_PIXELS * counted[0].second, counted[0].first)
        }
    }

    @Test
    fun `over the budget the same squares go with a copy as without`() {
        val kept =
            listOf<(Bitmap) -> Bitmap?>(::copying, { null }).map { hardware ->
                val tiles = tiles(FakeRegionSource(), budget = TIGHT, hardware = hardware)
                (0..5).forEach { row ->
                    tiles.want(row(row))
                    decoding.runAll()
                    assertTrue("over the budget at row $row", tiles.bytes <= TIGHT)
                }
                tiles.shown.keys.toSet()
            }
        assertEquals(kept[1], kept[0])
    }

    @Test
    fun `as the page makes it, a read of one square is copied and recycled, and counted as it was decoded`() {
        // The test runtime gives a software copy where a phone gives a hardware bitmap: only the copying shows here.
        val tiles = RegionTiles(source, scope, decoding, REGION_BUDGET)
        val one = RegionTile(1, 0, 5)

        tiles.want(listOf(one))
        decoding.runAll()

        assertTrue(source.given.single().isRecycled)
        assertFalse(
            tiles.shown
                .getValue(one)
                .asAndroidBitmap()
                .isRecycled,
        )
        assertEquals(TILE_SIDE.toLong() * TILE_SIDE * FULL_PIXEL_BYTES, tiles.bytes)
    }

    private companion object {
        /** One row of squares across the fake picture's 1080 pixels. */
        const val ROW_PIXELS = 1080L * TILE_SIDE

        /** Room for four squares of four bytes a pixel. */
        const val TIGHT = 4L * TILE_SIDE * TILE_SIDE * FULL_PIXEL_BYTES
    }
}
