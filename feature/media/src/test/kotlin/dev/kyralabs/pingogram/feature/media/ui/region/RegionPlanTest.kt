package dev.kyralabs.pingogram.feature.media.ui.region

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.Zoom
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.clampPan
import dev.kyralabs.pingogram.feature.media.ui.zoom.fittedSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.maxPan
import dev.kyralabs.pingogram.feature.media.ui.zoom.visiblePart
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RegionPlanTest {
    private val page = Size(1080f, 2340f)

    /** A tall screenshot: fitted 210.6 x 2340, decoded at rest 211 x 2340. */
    private val tall = IntSize(1080, 12000)
    private val tallRest = IntSize(211, 2340)
    private val tallBounds = boundsOf(tall, page)

    /** 1080 / 210.6: the tall picture fills the page's width, one picture pixel a screen pixel. */
    private val fill = 1080f / 210.6f

    /** A camera photo: fitted 1080 x 1440, decoded at rest 1536 x 2048. */
    private val camera = IntSize(3000, 4000)
    private val cameraRest = IntSize(1536, 2048)

    private val full = RegionBudget(REGION_BUDGET, FULL_PIXEL_BYTES)
    private val lowRam = RegionBudget(LOW_RAM_REGION_BUDGET, LOW_RAM_PIXEL_BYTES)

    private fun boundsOf(
        picture: IntSize,
        container: Size,
    ) = ZoomBounds(container, fittedSize(picture.width, picture.height, container))

    /** The tall picture at [scale], panned [vertical] of the way: 1 its top, 0 its middle, -1 its bottom. */
    private fun tallZoom(
        scale: Float,
        vertical: Float,
    ) = Zoom(scale, Offset(0f, maxPan(tallBounds, scale).y * vertical))

    private fun tallAt(
        scale: Float,
        vertical: Float,
        budget: RegionBudget = full,
    ) = planRegions(tall, tallRest, tallBounds, tallZoom(scale, vertical), budget)

    private fun grid(
        sample: Int,
        columns: IntRange,
        rows: IntRange,
    ): Set<RegionTile> = rows.flatMap { row -> columns.map { RegionTile(sample, it, row) } }.toSet()

    private fun assertTiles(
        expected: Set<RegionTile>,
        actual: List<RegionTile>,
    ) {
        assertEquals(expected, actual.toSet())
        assertEquals(expected.size, actual.size)
    }

    private fun List<RegionTile>.bytes(
        picture: IntSize,
        pixel: Int,
    ) = sumOf { it.bytes(picture, pixel) }

    /** Every square holds some of the part in view, and together they hold all of it. */
    private fun assertCovers(
        picture: IntSize,
        bounds: ZoomBounds,
        zoom: Zoom,
        tiles: List<RegionTile>,
    ) {
        val part = visiblePart(bounds, zoom)
        val left = part.left * picture.width
        val top = part.top * picture.height
        val right = part.right * picture.width
        val bottom = part.bottom * picture.height
        var area = 0.0
        tiles.forEach {
            val rect = it.rect(picture)
            val width = minOf(rect.right.toFloat(), right) - maxOf(rect.left.toFloat(), left)
            val height = minOf(rect.bottom.toFloat(), bottom) - maxOf(rect.top.toFloat(), top)
            assertTrue(width > 0f && height > 0f, "$it lies outside the part in view $part")
            area += width.toDouble() * height
        }
        val visible = (right - left).toDouble() * (bottom - top)
        assertEquals(visible, area, visible * AREA_TOLERANCE, "the squares leave part of the view empty")
    }

    /** Sorted by how far each square's middle shows from the page's middle. */
    private fun assertNearestFirst(
        picture: IntSize,
        bounds: ZoomBounds,
        zoom: Zoom,
        tiles: List<RegionTile>,
    ) {
        val distances =
            tiles.map {
                val side = (TILE_SIDE * it.sample).toFloat()
                val x = (it.column + 0.5f) * side / picture.width - 0.5f
                val y = (it.row + 0.5f) * side / picture.height - 0.5f
                (zoom.pan + Offset(x * bounds.content.width, y * bounds.content.height) * zoom.scale).getDistance()
            }
        distances.zipWithNext().forEach { (nearer, farther) ->
            assertTrue(nearer <= farther + DISTANCE_TOLERANCE, "not nearest first: $distances")
        }
    }

    // A tall picture

    @Test
    fun `a fitted picture asks for no squares`() {
        assertEquals(emptyList<RegionTile>(), planRegions(tall, tallRest, tallBounds, Zoom.Fit, full))
        assertEquals(emptyList<RegionTile>(), planRegions(tall, tallRest, tallBounds, Zoom.Fit, lowRam))
    }

    @Test
    fun `filling the width reads the rows in view at full size, at the top, the middle and the bottom`() {
        // In view 1080 x 2340 picture pixels, columns 0..2 (1080 / 512 = 2.1).
        // Top y 0..2340: rows 0..4 (4.57). Middle y 4830..7170: rows 9 (9.43)..14 (14.004).
        // Bottom y 9660..12000: rows 18 (18.87)..23 (23.4, the last).
        listOf(1f to 0..4, 0f to 9..14, -1f to 18..23).forEach { (vertical, rows) ->
            val tiles = tallAt(fill, vertical)

            assertTiles(grid(1, 0..2, rows), tiles)
            assertCovers(tall, tallBounds, tallZoom(fill, vertical), tiles)
            assertNearestFirst(tall, tallBounds, tallZoom(fill, vertical), tiles)
        }
    }

    @Test
    fun `on a low-RAM phone a long screenshot at full width is read at full resolution`() {
        // Six rows of 1080 x 512 x 2 = 1 105 920 bytes: 6 635 520, under 12 582 912.
        val tiles = tallAt(fill, 0f, lowRam)

        assertTiles(grid(1, 0..2, 9..14), tiles)
        tiles.groupBy { it.row }.values.forEach { row -> assertEquals(1_105_920L, row.bytes(tall, 2)) }
        assertEquals(6_635_520L, tiles.bytes(tall, LOW_RAM_PIXEL_BYTES))
    }

    @Test
    fun `on a low-RAM phone no place in a long screenshot takes more than six rows or less than full resolution`() {
        (-100..100).forEach { step ->
            val tiles = tallAt(fill, step / 100f, lowRam)

            assertTrue(tiles.all { it.sample == 1 }, "$step: $tiles")
            assertTrue(tiles.map { it.row }.distinct().size <= 6, "$step: $tiles")
            assertTrue(tiles.bytes(tall, LOW_RAM_PIXEL_BYTES) <= 6_635_520L, "$step")
        }
    }

    @Test
    fun `at four bytes a pixel under 12 MB the middle of a long screenshot is read at every second pixel`() {
        // Sample 1 would take 6 x 2 211 840 = 13 271 040 > 12 582 912. Sample 2: squares of 1024, columns 0..1,
        // rows 4 (4.7)..7 (7.002), each row 540 x 512 x 4 = 1 105 920.
        val budget = RegionBudget(LOW_RAM_REGION_BUDGET, FULL_PIXEL_BYTES)
        val middle = tallAt(fill, 0f, budget)

        assertTiles(grid(2, 0..1, 4..7), middle)
        assertEquals(4_423_680L, middle.bytes(tall, FULL_PIXEL_BYTES))
        // Top: five rows, 11 059 200. Bottom: five rows and 224 pixels, 12 026 880. Both fit, so both stay sharp.
        assertTiles(grid(1, 0..2, 0..4), tallAt(fill, 1f, budget))
        assertEquals(11_059_200L, tallAt(fill, 1f, budget).bytes(tall, FULL_PIXEL_BYTES))
        assertTiles(grid(1, 0..2, 18..23), tallAt(fill, -1f, budget))
        assertEquals(12_026_880L, tallAt(fill, -1f, budget).bytes(tall, FULL_PIXEL_BYTES))
    }

    @Test
    fun `at 2 and a half times every other pixel of a tall picture is read`() {
        // A picture pixel shows 210.6 * 2.5 / 1080 = 0.4875 screen pixels; log2(1/0.4875) = 1.04, so every 2nd.
        // In view: all the width, y 3600..8400. Squares of 1024: columns 0..1, rows 3 (3.5)..8 (8.2).
        assertTiles(grid(2, 0..1, 3..8), tallAt(2.5f, 0f))
    }

    @Test
    fun `at any place the squares hold the part in view and no more, nearest the middle first`() {
        listOf(1f, 0.6f, 0f, -0.3f, -1f).forEach { vertical ->
            listOf(2.5f, fill, 7f, fill * 2).forEach { scale ->
                val tiles = tallAt(scale, vertical)
                assertCovers(tall, tallBounds, tallZoom(scale, vertical), tiles)
                assertNearestFirst(tall, tallBounds, tallZoom(scale, vertical), tiles)
            }
        }
    }

    // Other pictures

    @Test
    fun `nothing is read where the copy decoded at rest is as sharp`() {
        // At 1.5 a picture pixel shows 0.54 screen pixels: every 2nd would give 1500 px, under the 1536 at rest.
        val bounds = boundsOf(camera, page)
        val zoom = Zoom(1.5f, Offset.Zero)

        assertEquals(emptyList<RegionTile>(), planRegions(camera, cameraRest, bounds, zoom, full))
        // With a copy at rest that is one pixel less sharp than that, the squares are asked for.
        val coarser = IntSize(1499, 1999)
        assertTrue(planRegions(camera, coarser, bounds, zoom, full).isNotEmpty())
    }

    @Test
    fun `zoomed past the copy at rest only the squares in view are read`() {
        // At 3: 3240 x 4320 shown; in view x 1000..2000 (columns 1..3), y 917..3083 (rows 1..6).
        val bounds = boundsOf(camera, page)
        val zoom = Zoom(3f, Offset.Zero)
        val tiles = planRegions(camera, cameraRest, bounds, zoom, full)

        assertTiles(grid(1, 1..3, 1..6), tiles)
        assertNearestFirst(camera, bounds, zoom, tiles)
        // 18 squares are 18 MiB at four bytes (fit 32, not 12) and 9 MiB at two (fit 12).
        assertTiles(grid(1, 1..3, 1..6), planRegions(camera, cameraRest, bounds, zoom, lowRam))
    }

    @Test
    fun `a photo decoded at its own size at rest, and a tiny one, never ask for squares`() {
        listOf(IntSize(2560, 1920), IntSize(40, 40)).forEach { picture ->
            val bounds = boundsOf(picture, page)
            SCALES.forEach { scale ->
                PANS.forEach { way ->
                    val zoom = Zoom(scale, clampPan(Offset(way.x * FAR, way.y * FAR), bounds, scale))
                    assertEquals(emptyList<RegionTile>(), planRegions(picture, picture, bounds, zoom, full), "$zoom")
                }
            }
        }
    }

    // The budget

    @Test
    fun `the budget is never passed, and a view is read coarser only when it does not fit`() {
        val pages = listOf(page, Size(2340f, 1080f), Size(2560f, 1600f))
        val pictures = listOf(tall, camera, IntSize(12000, 1080), IntSize(10000, 10000), IntSize(1025, 1025))
        val budgets = listOf(full, lowRam, RegionBudget(LOW_RAM_REGION_BUDGET, FULL_PIXEL_BYTES))
        var coarsened = 0
        pages.forEach { container ->
            pictures.forEach { picture ->
                budgets.forEach { coarsened += checkBudget(picture, container, it) }
            }
        }
        assertTrue(coarsened > 0, "no case needed a coarser sample")
    }

    /** How many views of [picture] in [container] were read coarser than the zoom shows. */
    private fun checkBudget(
        picture: IntSize,
        container: Size,
        budget: RegionBudget,
    ): Int {
        val bounds = boundsOf(picture, container)
        var coarsened = 0
        SCALES.filter { it > 1f }.forEach { scale ->
            PANS.forEach { way ->
                val zoom = Zoom(scale, clampPan(Offset(way.x * FAR, way.y * FAR), bounds, scale))
                val tiles = planRegions(picture, IntSize.Zero, bounds, zoom, budget)
                val case = "$picture in $container at $zoom, $budget"
                assertTrue(tiles.bytes(picture, budget.bytesPerPixel) <= budget.bytes, case)
                assertCovers(picture, bounds, zoom, tiles)
                val wanted = sampleFor(bounds.content.width * scale / picture.width)
                val used = tiles.first().sample
                if (used > wanted) {
                    coarsened++
                    val finer = allInView(picture, bounds, zoom, used / 2)
                    assertTrue(finer.bytes(picture, budget.bytesPerPixel) > budget.bytes, "needlessly coarse: $case")
                } else {
                    assertEquals(wanted, used, case)
                }
            }
        }
        return coarsened
    }

    private fun allInView(
        picture: IntSize,
        bounds: ZoomBounds,
        zoom: Zoom,
        sample: Int,
    ): List<RegionTile> {
        val part = visiblePart(bounds, zoom)
        val side = TILE_SIDE * sample
        return (0..(picture.height - 1) / side)
            .flatMap { row ->
                (0..(picture.width - 1) / side).map { RegionTile(sample, it, row) }
            }.filter {
                val rect = it.rect(picture)
                rect.right > part.left * picture.width && rect.left < part.right * picture.width &&
                    rect.bottom > part.top * picture.height && rect.top < part.bottom * picture.height
            }
    }

    @Test
    fun `a budget smaller than one square still comes to an end`() {
        val tiles = tallAt(fill, 0f, RegionBudget(0L, FULL_PIXEL_BYTES))

        assertTrue(tiles.size <= 1, "$tiles")
    }

    // Unknown sizes and sampling

    @Test
    fun `an unknown or empty size asks for nothing`() {
        val zoom = Zoom(3f, Offset.Zero)
        listOf(IntSize.Zero, IntSize(0, 100), IntSize(100, 0)).forEach {
            assertEquals(emptyList<RegionTile>(), planRegions(it, IntSize.Zero, tallBounds, zoom, full))
        }
        val empty = ZoomBounds(page, Size(0f, 0f))
        assertEquals(emptyList<RegionTile>(), planRegions(tall, tallRest, empty, zoom, full))
    }

    @Test
    fun `the sample is the power of two nearest a decoded pixel a screen pixel, never finer than the file`() {
        listOf(1f, 1.5f, 2f, 100f).forEach { assertEquals(1, sampleFor(it), "$it") }
        (0..10).forEach { assertEquals(1 shl it, sampleFor(1f / (1 shl it)), "1/${1 shl it}") }
        // The turning points are 2^-0.5 = 0.7071 and 2^-1.5 = 0.3536.
        assertEquals(1, sampleFor(0.71f))
        assertEquals(2, sampleFor(0.70f))
        assertEquals(2, sampleFor(0.36f))
        assertEquals(4, sampleFor(0.35f))
        listOf(1e-4f, 1e-30f, Float.MIN_VALUE, 0f).forEach { assertEquals(1024, sampleFor(it), "$it") }
    }

    // Squares

    @Test
    fun `a square holds its part of the picture, cut at the last column and row`() {
        assertEquals(IntRect(512, 512, 1024, 1024), RegionTile(1, 1, 1).rect(tall))
        assertEquals(IntRect(1024, 0, 1080, 512), RegionTile(1, 2, 0).rect(tall))
        assertEquals(IntRect(0, 11776, 512, 12000), RegionTile(1, 0, 23).rect(tall))
        assertEquals(IntRect(0, 10240, 1080, 12000), RegionTile(4, 0, 5).rect(tall))
    }

    @Test
    fun `a square takes the bytes of what it holds`() {
        assertEquals(1_048_576L, RegionTile(1, 0, 0).bytes(tall, 4))
        // The third column of a 1080 px wide picture is 56 px wide.
        assertEquals(56L * 512 * 4, RegionTile(1, 2, 0).bytes(tall, 4))
        assertEquals(56L * 224 * 2, RegionTile(1, 2, 23).bytes(tall, 2))
        // Sample 2 of 1025 x 1027: the second square holds 1 x 3 pixels, decoded 1 x 2.
        assertEquals(1L * 512 * 4, RegionTile(2, 1, 0).bytes(IntSize(1025, 1027), 4))
        assertEquals(1L * 2 * 4, RegionTile(2, 1, 1).bytes(IntSize(1025, 1027), 4))
        assertEquals(513, decoded(1025, 2))
        // A row of a 1080 px wide picture is 1080 x 512 x 4, not three full squares (3 MiB).
        assertEquals(2_211_840L, (0..2).sumOf { RegionTile(1, it, 0).bytes(tall, 4) })
    }

    private companion object {
        val SCALES = listOf(1f, 1.01f, 1.5f, 2f, 2.5f, 3f, 4f, 5f, 7.3f, 10.26f, 20f, 40f)
        val PANS = listOf(-1f, -0.37f, 0f, 0.61f, 1f).flatMap { x -> listOf(-1f, -0.2f, 0f, 1f).map { Offset(x, it) } }

        /** Farther than any pan within bounds, for [clampPan] to bring back. */
        const val FAR = 100_000f
        const val AREA_TOLERANCE = 0.001
        const val DISTANCE_TOLERANCE = 0.5f
    }
}
