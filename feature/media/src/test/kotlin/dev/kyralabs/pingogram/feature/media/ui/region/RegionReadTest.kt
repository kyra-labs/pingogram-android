package dev.kyralabs.pingogram.feature.media.ui.region

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.feature.media.ui.zoom.Zoom
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.fittedSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.maxPan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Which squares one read of the file takes together, and how its bitmap is cut back into them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionReadTest {
    private val tall = IntSize(1080, 12000)

    private fun rows(
        rows: IntRange,
        columns: IntRange = 0..2,
        sample: Int = 1,
    ) = rows.flatMap { row -> columns.map { RegionTile(sample, it, row) } }

    /** The reads until nothing of [wanted] is missing, [done] being decoded already. */
    private fun reads(
        wanted: List<RegionTile>,
        done: Set<RegionTile> = emptySet(),
    ): List<RegionRead> {
        val ready = done.toMutableSet()
        val reads = mutableListOf<RegionRead>()
        while (true) {
            val read = nextRead(wanted) { it !in ready } ?: return reads
            val first = wanted.first { it !in ready }
            assertTrue("$read lacks $first", first in read.tiles)
            assertTrue("$read reads what is there", read.tiles.all { it in wanted && it !in ready })
            ready += read.tiles
            reads += read
        }
    }

    /** The tall picture filling a 1080 x 2340 page's width, in the planner's own order. */
    private fun planned(vertical: Float): List<RegionTile> {
        val bounds = ZoomBounds(Size(1080f, 2340f), fittedSize(1080, 12000, Size(1080f, 2340f)))
        val scale = 1080f / 210.6f
        val zoom = Zoom(scale, Offset(0f, maxPan(bounds, scale).y * vertical))
        return planRegions(tall, IntSize(211, 2340), bounds, zoom, RegionBudget(REGION_BUDGET, FULL_PIXEL_BYTES))
    }

    @Test
    fun `six whole rows missing are read in three pairs`() {
        assertEquals(
            listOf(RegionRead(1, 0..2, 9..10), RegionRead(1, 0..2, 11..12), RegionRead(1, 0..2, 13..14)),
            reads(rows(9..14)),
        )
    }

    @Test
    fun `a full view in the planner's order takes three reads at the top of a tall picture`() {
        val reads = reads(planned(1f))

        assertEquals("$reads", 3, reads.size)
    }

    @Test
    fun `a full view in the planner's order takes three reads in the middle of a tall picture`() {
        val reads = reads(planned(0f))

        assertEquals("$reads", 3, reads.size)
    }

    @Test
    fun `a full view in the planner's order takes three reads at the bottom of a tall picture`() {
        val reads = reads(planned(-1f))

        assertEquals("$reads", 3, reads.size)
    }

    @Test
    fun `every read starts at the first missing square and takes only what is missing`() {
        listOf(1f, 0.37f, 0f, -0.61f, -1f).forEach { vertical ->
            val wanted = planned(vertical)
            // The checks are those of [reads].
            assertEquals(wanted.toSet(), reads(wanted).flatMap { it.tiles }.toSet())
        }
    }

    @Test
    fun `a run stops at a square already decoded`() {
        assertEquals(
            listOf(RegionRead(1, 0..0, 0..0), RegionRead(1, 2..2, 0..0), RegionRead(1, 0..2, 1..1)),
            reads(rows(0..1), done = setOf(RegionTile(1, 1, 0))),
        )
        assertEquals(
            listOf(RegionRead(1, 0..0, 0..1), RegionRead(1, 2..2, 0..1)),
            reads(rows(0..1), done = rows(0..1, 1..1).toSet()),
        )
    }

    @Test
    fun `rows that miss different columns are not read together, narrower or wider`() {
        assertEquals(
            listOf(RegionRead(1, 0..1, 0..0), RegionRead(1, 0..2, 1..1)),
            reads(rows(0..1), done = setOf(RegionTile(1, 2, 0))),
        )
        assertEquals(
            listOf(RegionRead(1, 0..2, 0..0), RegionRead(1, 0..1, 1..1)),
            reads(rows(0..1), done = setOf(RegionTile(1, 2, 1))),
        )
    }

    @Test
    fun `no read takes more than two rows`() {
        val reads = reads(rows(0..8))

        assertEquals(5, reads.size)
        assertTrue("$reads", reads.all { it.rows.count() <= READ_ROWS })
        assertEquals(2, READ_ROWS)
    }

    @Test
    fun `squares of another sample are not mixed into a read`() {
        val wanted = rows(0..0, 0..0, sample = 2) + rows(0..0, 1..1) + rows(1..1, 0..0, sample = 2)

        assertEquals(RegionRead(2, 0..0, 0..1), nextRead(wanted) { true })
    }

    @Test
    fun `with nothing missing or wanted there is no read`() {
        assertNull(nextRead(rows(0..3)) { false })
        assertNull(nextRead(emptyList()) { true })
    }

    @Test
    fun `a read's rectangle is cut at the picture's edges`() {
        assertEquals(IntRect(0, 11264, 1080, 12000), RegionRead(1, 0..2, 22..23).rect(tall))
        assertEquals(IntRect(1024, 0, 1080, 512), RegionRead(1, 2..2, 0..0).rect(tall))
        assertEquals(IntRect(0, 10240, 1080, 12000), RegionRead(4, 0..0, 5..5).rect(tall))
    }

    private fun blocks(
        width: Int,
        height: Int,
        config: Bitmap.Config,
    ): Bitmap {
        val bitmap = picture(width, height) { x, y -> Color.rgb(x / 8 % 256, y / 8 % 256, (x / 2048) * 40 + y / 64) }
        return if (config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(config, false)
    }

    private fun assertCutFrom(
        whole: Bitmap,
        part: Bitmap,
        rect: IntRect,
    ) {
        assertEquals(rect.width to rect.height, part.width to part.height)
        val expected = IntArray(rect.width * rect.height)
        whole.getPixels(expected, 0, rect.width, rect.left, rect.top, rect.width, rect.height)
        val actual = IntArray(rect.width * rect.height)
        part.getPixels(actual, 0, rect.width, 0, 0, rect.width, rect.height)
        assertTrue("pixels of $rect", expected.contentEquals(actual))
    }

    @Test
    fun `a read of two rows is cut into its six squares, pixel for pixel, in the source's format`() {
        listOf(Bitmap.Config.ARGB_8888, Bitmap.Config.RGB_565).forEach { config ->
            val whole = blocks(1080, 1024, config)
            val read = RegionRead(1, 0..2, 2..3)

            val parts = whole.cut(read, tall)

            assertEquals(read.tiles.toSet(), parts.keys)
            parts.forEach { (tile, bitmap) ->
                assertEquals(config, bitmap.config)
                assertCutFrom(whole, bitmap, tile.rect(tall).translate(0, -1024))
            }
        }
    }

    @Test
    fun `a read of one square is not copied`() {
        val bitmap = createBitmap(512, 512)

        assertSame(bitmap, bitmap.cut(RegionRead(1, 1..1, 1..1), tall).values.single())
    }

    @Test
    fun `a sampled read with odd sizes is cut without a gap or an overlap beyond a pixel`() {
        val picture = IntSize(2161, 4101)
        val read = RegionRead(2, 0..2, 2..3)
        val rect = read.rect(picture)
        // As a decoder gives it, rounded down or up.
        listOf(rect.width / 2 to rect.height / 2, decoded(rect.width, 2) to decoded(rect.height, 2)).forEach {
            val (width, height) = it
            val parts = createBitmap(width, height).cut(read, picture)

            val firstRow = read.columns.map { column -> parts.getValue(RegionTile(2, column, 2)).width }
            val firstColumn = read.rows.map { row -> parts.getValue(RegionTile(2, 0, row)).height }
            assertTrue("$firstRow for $width", width - firstRow.sum() in -1..1)
            assertTrue("$firstColumn for $height", height - firstColumn.sum() in -1..1)
            parts.forEach { (tile, part) ->
                val tileRect = tile.rect(picture)
                assertTrue("$tile", decoded(tileRect.width, 2) - part.width in -1..1)
                assertTrue("$tile", decoded(tileRect.height, 2) - part.height in -1..1)
            }
        }
    }
}
