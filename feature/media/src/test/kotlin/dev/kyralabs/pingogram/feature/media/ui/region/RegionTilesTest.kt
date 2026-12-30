package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.Zoom
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.clampPan
import dev.kyralabs.pingogram.feature.media.ui.zoom.fittedSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.maxPan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/** [RegionTiles] with a source that records what it is asked for, and a decoding thread stepped by hand. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionTilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val source = FakeRegionSource()
    private val decoding = SteppedDispatcher()
    private val job = Job()

    // Unconfined stands for the main thread: a read is asked for and delivered at once.
    private val scope = CoroutineScope(job + Dispatchers.Unconfined)

    // Kept in software, so that what is shown can be weighed and read; the copies are RegionTilesHardwareTest's.
    private fun tiles(
        from: FakeRegionSource = source,
        budget: Long = REGION_BUDGET,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888,
    ) = RegionTiles(from, scope, decoding, budget, config, hardware = { null })

    private fun rows(
        rows: IntRange,
        columns: IntRange = 0..2,
        sample: Int = 1,
    ) = rows.flatMap { row -> columns.map { RegionTile(sample, it, row) } }

    private fun rect(
        rows: IntRange,
        columns: IntRange = 0..2,
        sample: Int = 1,
    ): Pair<IntRect, Int> = RegionRead(sample, columns, rows).rect(source.size) to sample

    private fun RegionTiles.held(): Long = shown.values.sumOf { it.asAndroidBitmap().allocationByteCount.toLong() }

    /** Steps past what was cancelled in the queue, up to and including the next decode, if one is left. */
    private fun decodeOne(from: FakeRegionSource) {
        val before = from.asked.size
        var more = true
        while (more && from.asked.size == before) more = decoding.step()
    }

    @Test
    fun `one full view of a tall picture is read with three decode calls`() {
        val bounds = ZoomBounds(Size(1080f, 2340f), fittedSize(1080, 12000, Size(1080f, 2340f)))
        val zoom = Zoom(1080f / 210.6f, Offset.Zero)
        val budget = RegionBudget(REGION_BUDGET, FULL_PIXEL_BYTES)
        val plan = planRegions(source.size, IntSize(211, 2340), bounds, zoom, budget)
        val tiles = tiles()

        tiles.want(plan)
        decoding.runAll()

        assertEquals(plan.toSet(), tiles.shown.keys)
        assertEquals(setOf(rect(9..10), rect(11..12), rect(13..14)), source.asked.toSet())
        assertEquals(3, source.asked.size)
    }

    @Test
    fun `six rows wanted top down are read in three calls, one a step`() {
        val tiles = tiles()

        tiles.want(rows(0..5))
        assertTrue(tiles.shown.isEmpty())
        decoding.step()
        assertEquals(rows(0..1).toSet(), tiles.shown.keys)
        decoding.runAll()

        assertEquals(listOf(rect(0..1), rect(2..3), rect(4..5)), source.asked)
        assertEquals(rows(0..5).toSet(), tiles.shown.keys)
        assertEquals(List(3) { Bitmap.Config.ARGB_8888 }, source.configs)
        assertEquals(source.size, tiles.picture)
    }

    @Test
    fun `without memory for a square all of them go and none is asked for again, the app going on`() {
        val tiles = tiles()
        tiles.want(rows(0..5))
        decodeOne(source)
        assertEquals(rows(0..1).toSet(), tiles.shown.keys)

        source.outOfMemory = true
        decoding.runAll()
        assertTrue(tiles.shown.isEmpty())
        assertTrue(source.given.all { it.isRecycled })

        source.outOfMemory = false
        val asked = source.asked.size
        tiles.want(rows(2..5))
        decoding.runAll()
        assertEquals(asked, source.asked.size)
        assertTrue(tiles.shown.isEmpty())
        assertTrue(job.isActive)
    }

    @Test
    fun `after a pan the read under way ends, the next starts at the new first missing square`() {
        val tiles = tiles()
        tiles.want(rows(0..5))
        // Rows 0 and 1 land, and the read of rows 2 and 3 is under way at once.
        decoding.step()

        // Row 5 is now the most wanted, then 6, 1.
        tiles.want(rows(5..6) + rows(1..1))
        decoding.runAll()

        // Rows 4, which left the view before its turn, is never asked for.
        assertEquals(listOf(rect(0..1), rect(2..3), rect(5..6)), source.asked)
        assertEquals((rows(5..6) + rows(1..1)).toSet(), tiles.shown.keys)
    }

    @Test
    fun `squares already there are not decoded again`() {
        val tiles = tiles()
        tiles.want(rows(0..1))
        decoding.runAll()

        tiles.want(rows(1..2))
        decoding.runAll()

        assertEquals(listOf(rect(0..1), rect(2..2)), source.asked)
    }

    @Test
    fun `a part that cannot be decoded is not asked for again, and the others show`() {
        val tiles = tiles()
        source.broken += rect(2..3).first

        tiles.want(rows(0..5))
        decoding.runAll()
        tiles.want(rows(0..5))
        decoding.runAll()

        assertEquals((rows(0..1) + rows(4..5)).toSet(), tiles.shown.keys)
        assertEquals(listOf(rect(0..1), rect(2..3), rect(4..5)), source.asked)
    }

    @Test
    fun `coarser squares stay until every finer one is ready`() {
        val tiles = tiles()
        val coarse = rows(0..0, 0..1, sample = 2)
        tiles.want(coarse)
        decoding.runAll()

        tiles.want(rows(0..3))
        decoding.step()

        assertEquals((coarse + rows(0..1)).toSet(), tiles.shown.keys)
        decoding.step()
        assertEquals(rows(0..3).toSet(), tiles.shown.keys)
    }

    @Test
    fun `a coarser square stays under a finer part that cannot be decoded`() {
        val tiles = tiles()
        val coarse = rows(0..0, 0..0, sample = 2)
        tiles.want(coarse)
        decoding.runAll()
        source.broken += rect(1..1, 0..0).first

        // The finer squares under the coarse one; the lower row can't be decoded.
        tiles.want(listOf(RegionTile(1, 0, 0), RegionTile(1, 1, 0), RegionTile(1, 0, 1)))
        decoding.runAll()

        assertTrue("${tiles.shown.keys.toList()}", tiles.shown.keys.containsAll(coarse))
    }

    @Test
    fun `over the budget squares no longer wanted make room at once`() {
        val two = rows(0..3).sumOf { it.bytes(source.size, 4) }
        val tiles = tiles(budget = two)
        tiles.want(rows(0..3))
        decoding.runAll()

        tiles.want(rows(10..13))

        // Room for the next read is made before it lands.
        assertEquals(rows(2..3).size, tiles.shown.size)
        repeat(2) {
            decoding.step()
            assertTrue("${tiles.bytes}", tiles.bytes <= two)
        }
        assertEquals(rows(10..13).toSet(), tiles.shown.keys)
    }

    @Test
    fun `where the budget needs room, squares outside the view go before a coarser one under it`() {
        val coarse = RegionTile(2, 0, 0)
        val far = rows(8..9)
        val near = rows(0..0)
        val held = (far + coarse).sumOf { it.bytes(source.size, 4) }
        // One byte short of room for the view's first read: one square has to go.
        val tiles = tiles(budget = held + near.sumOf { it.bytes(source.size, 4) } - 1)
        tiles.want(listOf(coarse))
        decoding.runAll()
        tiles.want(listOf(coarse) + far)
        decoding.runAll()
        assertEquals((far + coarse).toSet(), tiles.shown.keys)

        tiles.want(near)

        assertTrue("the coarser square under the view went", coarse in tiles.shown.keys)
        assertEquals(far.size - 1, tiles.shown.keys.count { it in far })
    }

    @Test
    fun `a read cut into squares is let go at once, a read of one square is that square`() {
        val tiles = tiles()
        tiles.want(rows(0..0))
        decoding.runAll()
        assertTrue("the row's bitmap waits for the collector", source.given.single().isRecycled)
        assertTrue(tiles.shown.values.none { it.asAndroidBitmap().isRecycled })

        val one = RegionTile(1, 0, 5)
        tiles.want(listOf(one))
        decoding.runAll()

        assertSame(source.given.last(), tiles.shown.getValue(one).asAndroidBitmap())
        assertFalse(source.given.last().isRecycled)
    }

    @Test
    fun `while the view moves only the squares asked for that are still in view are started`() {
        val tiles = tiles()
        tiles.want(rows(0..5))

        // Rows 8 and 9 were never asked for, so they wait for the view to rest.
        tiles.narrow(rows(4..5) + rows(8..9))
        decoding.runAll()

        // The read of rows 0 and 1 was under way; rows 2 and 3 left the view before their turn.
        assertEquals(listOf(rect(0..1), rect(4..5)), source.asked)
        assertEquals((rows(0..1) + rows(4..5)).toSet(), tiles.shown.keys)
    }

    @Test
    fun `a view narrowed to nothing starts nothing and drops nothing decoded`() {
        val tiles = tiles()
        tiles.want(rows(0..5))
        decoding.step()

        tiles.narrow(emptyList())
        decoding.runAll()

        assertEquals(listOf(rect(0..1), rect(2..3)), source.asked)
        assertEquals(rows(0..3).toSet(), tiles.shown.keys)
    }

    @Test
    fun `the view wanted after it moved is decoded in full`() {
        val tiles = tiles()
        tiles.want(rows(0..5))
        tiles.narrow(emptyList())
        decoding.runAll()

        tiles.want(rows(0..5))
        decoding.runAll()

        assertEquals(listOf(rect(0..1), rect(2..3), rect(4..5)), source.asked)
        assertEquals(rows(0..5).toSet(), tiles.shown.keys)
    }

    @Test
    fun `cleared while the view moves, the next view wanted is decoded in full`() {
        val tiles = tiles()
        tiles.want(rows(0..1))
        tiles.narrow(emptyList())
        tiles.clear()
        decoding.runAll()

        tiles.want(rows(4..7))
        decoding.runAll()

        assertEquals(rows(4..7).toSet(), tiles.shown.keys)
    }

    @Test
    fun `squares no longer wanted are kept while the finer ones are missing and there is room`() {
        val tiles = tiles()
        tiles.want(rows(0..1))
        decoding.runAll()

        tiles.want(rows(10..13))

        assertEquals(rows(0..1).toSet(), tiles.shown.keys)
    }

    @Test
    fun `the squares never pass the budget through a long run of zooming and panning`() {
        longRun(REGION_BUDGET, Bitmap.Config.ARGB_8888)
    }

    @Test
    fun `on a low-RAM phone the squares never pass its budget through a long run`() {
        longRun(LOW_RAM_REGION_BUDGET, Bitmap.Config.RGB_565)
    }

    private fun longRun(
        limit: Long,
        config: Bitmap.Config,
    ) {
        val large = FakeRegionSource(IntSize(6000, 8000))
        val tiles = tiles(large, limit, config)
        val bounds = ZoomBounds(Size(1080f, 2340f), fittedSize(6000, 8000, Size(1080f, 2340f)))
        val random = Random(11)
        var most = 0L

        fun check() {
            assertEquals(tiles.held(), tiles.bytes)
            most = maxOf(most, tiles.bytes)
        }
        repeat(RUNS) {
            val scale = 1f + random.nextFloat() * 12f
            val max = maxPan(bounds, scale)
            val way = Offset(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1)
            val zoom = Zoom(scale, clampPan(Offset(way.x * max.x, way.y * max.y), bounds, scale))
            val budget = RegionBudget(limit, tiles.bytesPerPixel)
            val plan = planRegions(large.size, IntSize(1536, 2048), bounds, zoom, budget)
            tiles.want(plan)
            check()
            repeat(random.nextInt(plan.size / 2 + 2)) {
                decodeOne(large)
                check()
            }
        }
        decoding.runAll()

        assertTrue("$most held of $limit", most <= limit)
        assertTrue("the run never came near the budget: $most", most > limit / 2)
        assertTrue(large.configs.all { it == config })
    }

    @Test
    fun `asked for in RGB_565, two bytes a pixel are counted`() {
        val tiles = tiles(config = Bitmap.Config.RGB_565)
        assertEquals(LOW_RAM_PIXEL_BYTES, tiles.bytesPerPixel)

        tiles.want(rows(0..1))
        decoding.runAll()

        assertEquals(LOW_RAM_PIXEL_BYTES, tiles.bytesPerPixel)
        assertEquals(1080L * 1024 * 2, tiles.bytes)
        assertEquals(tiles.held(), tiles.bytes)
    }

    @Test
    fun `a part that comes back in another format is counted at four bytes a pixel from then on`() {
        val clear = FakeRegionSource(opaque = false)
        val tiles = tiles(clear, config = Bitmap.Config.RGB_565)
        assertEquals(LOW_RAM_PIXEL_BYTES, tiles.bytesPerPixel)

        tiles.want(rows(0..1))
        decoding.runAll()

        assertEquals(FULL_PIXEL_BYTES, tiles.bytesPerPixel)
        assertEquals(1080L * 1024 * 4, tiles.bytes)
    }

    @Test
    fun `asked for in the usual format, four bytes a pixel are counted`() {
        assertEquals(FULL_PIXEL_BYTES, tiles().bytesPerPixel)
    }

    @Test
    fun `wanting nothing lets every square go`() {
        val tiles = tiles()
        tiles.want(rows(0..5))
        decoding.step()

        tiles.want(emptyList())
        decoding.runAll()

        assertTrue(tiles.shown.isEmpty())
        // The read of rows 2 and 3 was under way; no third one starts.
        assertEquals(listOf(rect(0..1), rect(2..3)), source.asked)
    }

    @Test
    fun `cleared, nothing is held and nothing more is decoded`() {
        val tiles = tiles()
        tiles.want(rows(0..5))
        decoding.step()

        tiles.clear()
        decoding.runAll()

        assertTrue(tiles.shown.isEmpty())
        assertEquals(0L, tiles.bytes)
        assertEquals(1, source.asked.size)
        assertTrue(job.children.none())
    }

    @Test
    fun `a read that lands as the page clears is not added, and the next view starts afresh`() {
        val tiles = tiles()
        tiles.want(rows(0..3))
        source.meanwhile = tiles::clear

        decoding.runAll()

        assertTrue(tiles.shown.isEmpty())
        assertEquals(1, source.asked.size)
        tiles.want(rows(0..1))
        decoding.runAll()
        assertEquals(rows(0..1).toSet(), tiles.shown.keys)
    }

    @Test
    fun `a read that lands as it has left the view is not added`() {
        val tiles = tiles()
        tiles.want(rows(0..1))
        source.meanwhile = { tiles.want(rows(5..5)) }

        decoding.runAll()

        assertEquals(rows(5..5).toSet(), tiles.shown.keys)
    }

    @Test
    fun `closing lets the squares and the file go`() {
        val tiles = tiles()
        tiles.want(rows(0..3))
        decoding.step()

        tiles.close()
        decoding.runAll()

        assertTrue(tiles.shown.isEmpty())
        assertTrue(source.closed)
        assertEquals(1, source.asked.size)
    }

    @Test
    fun `a 16-bit picture is counted at what its bitmaps really take`() {
        val file = folder.newFile("deep.png").apply { writeBytes(deepPng(600, 600)) }
        val real = requireNotNull(FileRegionSource.open(file.path, 1))
        val tiles = RegionTiles(real, scope, decoding, REGION_BUDGET)

        tiles.want(listOf(RegionTile(1, 0, 0)))
        decoding.runAll()

        val bitmap =
            tiles.shown.values
                .single()
                .asAndroidBitmap()
        println("16-bit PNG: ${bitmap.config}, ${bitmap.allocationByteCount} bytes for ${bitmap.width} squared")
        assertEquals(bitmap.allocationByteCount, bitmap.width * bitmap.height * tiles.bytesPerPixel)
        tiles.close()
    }

    @Test
    fun `a page that plans again once a picture proves transparent stays within the low-RAM budget`() {
        val clear = FakeRegionSource(opaque = false)
        val tiles = tiles(clear, LOW_RAM_REGION_BUDGET, Bitmap.Config.RGB_565)
        val bounds = ZoomBounds(Size(1080f, 2340f), fittedSize(1080, 12000, Size(1080f, 2340f)))
        val zoom = Zoom(1080f / 210.6f, Offset.Zero)

        fun plan() =
            planRegions(
                clear.size,
                IntSize(211, 2340),
                bounds,
                zoom,
                RegionBudget(LOW_RAM_REGION_BUDGET, tiles.bytesPerPixel),
            )
        tiles.want(plan())
        decoding.step()
        tiles.want(plan())
        decoding.runAll()

        assertTrue("${tiles.bytes}", tiles.bytes <= LOW_RAM_REGION_BUDGET)
        assertEquals(plan().toSet(), tiles.shown.keys)

        // Without the second plan the first one, made for two bytes a pixel, is read to its end.
        tiles.clear()
        val fresh = tiles(FakeRegionSource(opaque = false), LOW_RAM_REGION_BUDGET, Bitmap.Config.RGB_565)
        fresh.want(planRegions(clear.size, IntSize(211, 2340), bounds, zoom, RegionBudget(LOW_RAM_REGION_BUDGET, 2)))
        decoding.runAll()
        println("RGB_565 plan never made again, transparent: ${fresh.bytes} held of $LOW_RAM_REGION_BUDGET")
    }

    private companion object {
        const val RUNS = 150
    }
}
