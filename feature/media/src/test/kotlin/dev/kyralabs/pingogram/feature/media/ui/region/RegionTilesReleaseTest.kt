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
import kotlin.random.Random

/** That [RegionTiles] frees a square's memory itself when the square goes, and never one the page still draws. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionTilesReleaseTest {
    private val source = FakeRegionSource()
    private val decoding = SteppedDispatcher()
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)

    /** Every copy the store was given for a square. */
    private val copies = mutableListOf<Bitmap>()

    private fun tiles(
        budget: Long = REGION_BUDGET,
        hardware: (Bitmap) -> Bitmap? = { createBitmap(1, 1).also(copies::add) },
    ) = RegionTiles(source, scope, decoding, budget, hardware = hardware)

    private fun row(
        row: Int,
        sample: Int = 1,
    ) = (0..2 / sample).map { RegionTile(sample, it, row) }

    private fun RegionTiles.bitmaps() = shown.values.map { it.asAndroidBitmap() }

    /** Every copy is either shown and whole, or gone and recycled. */
    private fun assertOnlyShownHeld(tiles: RegionTiles) {
        val shown = tiles.bitmaps().toSet()
        assertTrue("a shown square is recycled", shown.none { it.isRecycled })
        assertTrue("a square that left is still held", copies.filterNot { it in shown }.all { it.isRecycled })
    }

    @Test
    fun `a square dropped for the next view is recycled, the new view's squares are not`() {
        val tiles = tiles()
        tiles.want(row(0))
        decoding.runAll()
        val first = tiles.bitmaps()

        tiles.want(row(5))
        decoding.runAll()

        assertEquals(3, first.size)
        assertTrue(first.all { it.isRecycled })
        assertEquals(row(5).toSet(), tiles.shown.keys)
        assertOnlyShownHeld(tiles)
    }

    @Test
    fun `a software square kept without a copy is recycled when it is dropped`() {
        val tiles = tiles(hardware = { null })
        tiles.want(row(0))
        decoding.runAll()
        val first = tiles.bitmaps()

        tiles.want(row(5))
        decoding.runAll()

        assertTrue(first.all { it.isRecycled })
        assertTrue(tiles.bitmaps().none { it.isRecycled })
    }

    @Test
    fun `cleared, every square is recycled and none is left to draw`() {
        val tiles = tiles()
        tiles.want(row(0) + row(1))
        decoding.runAll()
        val held = tiles.bitmaps()

        tiles.clear()

        assertEquals(6, held.size)
        assertTrue(held.all { it.isRecycled })
        assertTrue(tiles.shown.isEmpty())
        assertEquals(0L, tiles.bytes)
    }

    @Test
    fun `squares of a read the view left meanwhile never show and are recycled`() {
        val tiles = tiles()
        source.meanwhile = { tiles.want(row(5)) }

        tiles.want(row(0))
        decoding.runAll()

        assertEquals(row(5).toSet(), tiles.shown.keys)
        assertEquals(6, copies.size)
        assertOnlyShownHeld(tiles)
    }

    @Test
    fun `squares of a read cancelled while it ran are recycled`() {
        val tiles = tiles()
        source.meanwhile = { tiles.clear() }

        tiles.want(row(0))
        decoding.runAll()

        assertEquals(3, copies.size)
        assertTrue(copies.all { it.isRecycled })
        assertTrue(tiles.shown.isEmpty())
    }

    @Test
    fun `a square that shows is not decoded a second time by a read beside it, and stays whole`() {
        val tiles = tiles()
        val one = RegionTile(1, 1, 0)
        tiles.want(listOf(one))
        decoding.runAll()
        val before = tiles.shown.getValue(one).asAndroidBitmap()

        tiles.want(listOf(RegionTile(1, 0, 0), RegionTile(1, 2, 0), one))
        decoding.runAll()

        assertEquals(row(0).toSet(), tiles.shown.keys)
        assertSame(before, tiles.shown.getValue(one).asAndroidBitmap())
        assertFalse(before.isRecycled)
        assertEquals(3, copies.size)
    }

    @Test
    fun `through a long run of views, drops and clears only what shows is held`() {
        val tiles = tiles(budget = TIGHT)
        val random = Random(SEED)
        repeat(RUNS) { run ->
            val sample = if (random.nextBoolean()) 1 else 2
            val top = random.nextInt(ROWS / sample)
            tiles.want(row(top, sample) + row(top + 1, sample))
            when (random.nextInt(CHOICES)) {
                0 -> decoding.step()
                1 -> tiles.clear()
                else -> decoding.runAll()
            }
            assertTrue("a shown square is recycled at run $run", tiles.bitmaps().none { it.isRecycled })
        }
        decoding.runAll()

        assertOnlyShownHeld(tiles)
        tiles.close()
        assertTrue(copies.all { it.isRecycled })
    }

    private companion object {
        /** Room for eight squares of four bytes a pixel. */
        const val TIGHT = 8L * TILE_SIDE * TILE_SIDE * FULL_PIXEL_BYTES
        const val SEED = 7
        const val RUNS = 200
        const val ROWS = 10
        const val CHOICES = 4
    }
}
