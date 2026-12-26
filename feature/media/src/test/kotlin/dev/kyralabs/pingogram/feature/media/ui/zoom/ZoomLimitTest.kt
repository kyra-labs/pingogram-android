package dev.kyralabs.pingogram.feature.media.ui.zoom

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [maxScaleFor]: how far pictures of different shapes zoom on a 1080 × 2340 page, and what keeps to that limit. */
class ZoomLimitTest {
    private val portrait = Size(1080f, 2340f)
    private val landscape = Size(2340f, 1080f)

    private fun bounds(
        width: Int,
        height: Int,
        page: Size = portrait,
    ): ZoomBounds {
        val fitted = ZoomBounds(page, fittedSize(width, height, page))
        return fitted.copy(maxScale = maxScaleFor(fitted, IntSize(width, height)))
    }

    @Test
    fun `a tall screenshot zooms past filling the width, to its own pixels two wide`() {
        val tall = bounds(1080, 12_000)

        assertEquals(5.13f, fillScale(tall), DELTA)
        assertEquals(10.26f, tall.maxScale, DELTA)
        assertEquals(17.09f, bounds(1080, 20_000).maxScale, DELTA)
    }

    @Test
    fun `a large camera photo zooms a little past five times`() {
        assertEquals(5.56f, bounds(3000, 4000).maxScale, DELTA)
    }

    @Test
    fun `a photo of ordinary size keeps five times`() {
        assertEquals(MAX_SCALE, bounds(2560, 1920).maxScale)
        assertEquals(MAX_SCALE, bounds(40, 40).maxScale)
    }

    @Test
    fun `a panorama zooms as far as filling the page's height`() {
        assertEquals(8.67f, bounds(2560, 640).maxScale, DELTA)
    }

    @Test
    fun `an unknown size zooms five times, or as far as filling the page`() {
        val whole = ZoomBounds(portrait, fittedSize(0, 0, portrait))
        assertEquals(MAX_SCALE, maxScaleFor(whole, IntSize.Zero))

        val tallShape = ZoomBounds(portrait, fittedSize(1080, 20_000, portrait))
        assertEquals(8.55f, maxScaleFor(tallShape, IntSize.Zero), DELTA)
    }

    @Test
    fun `no picture zooms past the farthest scale`() {
        assertEquals(FARTHEST_SCALE, bounds(20, 20_000).maxScale)
    }

    @Test
    fun `on a landscape page a tall screenshot still fills the width`() {
        assertEquals(24.07f, bounds(1080, 12_000, landscape).maxScale, DELTA)
    }

    @Test
    fun `a double tap on a tall picture fills the width around the tapped point, and again fits it`() {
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
    fun `a pinch stops at the picture's own limit and never goes under fitted`() {
        val tall = bounds(1080, 12_000)

        val far = transformed(Zoom.Fit, tall, Offset.Zero, scaleChange = 100f, panChange = Offset.Zero)
        val near = transformed(far, tall, Offset.Zero, scaleChange = 0.001f, panChange = Offset.Zero)

        assertEquals(tall.maxScale, far.scale)
        assertEquals(MIN_SCALE, near.scale)
    }

    @Test
    fun `without a limit of its own a picture zooms five times`() {
        val plain = ZoomBounds(portrait, Size(1080f, 1440f))

        val far = transformed(Zoom.Fit, plain, Offset.Zero, scaleChange = 100f, panChange = Offset.Zero)

        assertEquals(MAX_SCALE, plain.maxScale)
        assertEquals(MAX_SCALE, far.scale)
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
    }
}
