package dev.kyralabs.pingogram.feature.media.ui.zoom

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable

/** How far pictures of different shapes and real sizes zoom on a double tap and a pinch ([ZoomBounds]). */
class ZoomLimitTest {
    private val portrait = Size(1080f, 2340f)
    private val landscape = Size(2340f, 1080f)

    private fun bounds(
        width: Int,
        height: Int,
        page: Size = portrait,
    ) = ZoomBounds(page, fittedSize(width, height, page), IntSize(width, height))

    /** A picture of [width] × [height] in [page], and how far it goes on a double tap and at most. */
    private data class Row(
        val width: Int,
        val height: Int,
        val doubleTap: Float,
        val limit: Float,
    )

    private val portraitRows =
        listOf(
            Row(1080, 12_000, 5.13f, 10.26f),
            Row(1080, 20_000, 8.55f, 17.09f),
            Row(3000, 4000, 2.5f, 5.56f),
            Row(2560, 1920, 2.89f, 5f),
            Row(2560, 640, 5f, 5f),
            Row(1280, 200, 5f, 5f),
            Row(900, 100, 5f, 5f),
            Row(12_000, 2000, 13f, 22.22f),
            Row(20, 20_000, 5f, 17.09f),
        )
    private val landscapeRows = listOf(Row(1080, 12_000, 24.07f, 24.07f))

    private fun forEachRow(check: (row: Row, bounds: ZoomBounds, name: String) -> Unit) {
        val pages = listOf(portrait to portraitRows, landscape to landscapeRows)
        assertAll(
            pages.flatMap { (page, rows) ->
                rows.map { row ->
                    val name = "${row.width} x ${row.height} on ${page.width.toInt()} x ${page.height.toInt()}"
                    Executable { check(row, bounds(row.width, row.height, page), name) }
                }
            },
        )
    }

    private fun pinched(bounds: ZoomBounds): Zoom =
        (1..PINCHES).fold(Zoom.Fit) { zoom, _ ->
            transformed(zoom, bounds, Offset.Zero, scaleChange = 1.5f, panChange = Offset.Zero)
        }

    @Test
    fun `each shape and size has its double tap and its limit`() {
        forEachRow { row, bounds, name ->
            assertAll(
                name,
                { assertEquals(row.doubleTap, bounds.doubleTapScale, DELTA, "$name, double tap") },
                { assertEquals(row.limit, bounds.maxScale, DELTA, "$name, limit") },
            )
        }
    }

    @Test
    fun `a double tap and pinches reach those scales and no further`() {
        forEachRow { row, bounds, name ->
            val tapped = doubleTapTarget(bounds, Zoom.Fit, Offset(80f, 50f))
            assertAll(
                name,
                { assertEquals(row.doubleTap, tapped.scale, DELTA, "$name, double tapped") },
                { assertEquals(row.limit, pinched(bounds).scale, DELTA, "$name, pinched") },
                { assertEquals(Zoom.Fit, doubleTapTarget(bounds, tapped, Offset.Zero), "$name, tapped again") },
            )
        }
    }

    @Test
    fun `while only the shape is known a picture zooms five times`() {
        val tallShape = ZoomBounds(portrait, fittedSize(1080, 20_000, portrait))

        assertEquals(MAX_SCALE, tallShape.doubleTapScale)
        assertEquals(MAX_SCALE, tallShape.maxScale)
        assertEquals(MAX_SCALE, doubleTapTarget(tallShape, Zoom.Fit, Offset.Zero).scale)
        assertEquals(MAX_SCALE, pinched(tallShape).scale)
    }

    @Test
    fun `while only the shape is known a double tap still fills the page within five times`() {
        val shape = ZoomBounds(portrait, fittedSize(2000, 1000, portrait))
        val whole = ZoomBounds(portrait, fittedSize(0, 0, portrait))

        assertEquals(4.33f, shape.doubleTapScale, DELTA)
        assertEquals(DOUBLE_TAP_SCALE, whole.doubleTapScale)
        assertEquals(MAX_SCALE, whole.maxScale)
    }

    @Test
    fun `a small picture keeps the usual double tap and limit`() {
        val small = bounds(40, 40)

        assertEquals(DOUBLE_TAP_SCALE, small.doubleTapScale)
        assertEquals(MAX_SCALE, small.maxScale)
    }

    @Test
    fun `no picture zooms past the farthest scale`() {
        val strip = bounds(10, 100_000)

        assertEquals(FARTHEST_SCALE, strip.maxScale)
        assertEquals(FARTHEST_SCALE, pinched(strip).scale)
    }

    @Test
    fun `a double tap on a tall picture fills the width around the tapped point`() {
        val tall = bounds(1080, 12_000)
        val tap = Offset(80f, 500f)

        val zoomed = doubleTapTarget(tall, Zoom.Fit, tap)

        assertEquals(fillScale(tall), zoomed.scale)
        // Exactly the page's width: nothing to move sideways, and the tapped row stays under the finger.
        assertEquals(0f, zoomed.pan.x, DELTA)
        assertEquals(tap.y, zoomed.pan.y + tap.y * zoomed.scale, DELTA)
        assertEquals(Zoom.Fit, doubleTapTarget(tall, zoomed, tap))
    }

    @Test
    fun `a pinch never goes under fitted`() {
        val tall = bounds(1080, 12_000)

        val near = transformed(pinched(tall), tall, Offset.Zero, scaleChange = 0.001f, panChange = Offset.Zero)

        assertEquals(MIN_SCALE, near.scale)
    }

    @Test
    fun `after rotating, a zoomed picture stays within the new page's limit`() {
        val wide = bounds(1080, 12_000, landscape)
        val narrow = bounds(1080, 12_000)
        val zoom = ZoomState()
        zoom.bounds = wide
        zoom.transform(centroid = Offset.Zero, scaleChange = 100f, panChange = Offset.Zero)

        zoom.bounds = narrow

        assertTrue(zoom.zoom.scale <= narrow.maxScale, "${zoom.zoom.scale} is past ${narrow.maxScale}")
    }

    private companion object {
        const val DELTA = 0.01f

        /** Enough pinches of one and a half to pass any limit. */
        const val PINCHES = 20
    }
}
