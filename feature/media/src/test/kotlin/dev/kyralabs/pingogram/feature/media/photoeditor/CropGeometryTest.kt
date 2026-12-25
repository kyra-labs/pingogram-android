package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.feature.media.photoeditor.CropGeometry.toCrop
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Where the editor's canvas puts the photo and its frame: fitted within the handles' margin and zoomed while cropping,
 * its crop fitted while drawing, halfway between as the mode changes; which handle a touch takes; the zoom's limits.
 */
class CropGeometryTest {
    private val canvas = Fitting(Size(1000f, 800f), MARGIN)

    @Test
    fun `while cropping the whole photo fits within the margin, zoomed and panned about the centre`() {
        assertRect(Rect(100f, 50f, 900f, 750f), photo(aspect = 8f / 7f, view = Viewport()))
        assertRect(Rect(-300f, -300f, 1300f, 1100f), photo(aspect = 8f / 7f, view = Viewport(zoom = 2f)))
        assertRect(
            Rect(-250f, -350f, 1350f, 1050f),
            photo(aspect = 8f / 7f, view = Viewport(zoom = 2f, pan = Offset(50f, -50f))),
        )
    }

    @Test
    fun `while drawing the crop fills the fitted space, and halfway as the mode changes`() {
        val crop = Rect(0.5f, 0f, 1f, 0.5f)
        // The crop is a quarter of a square photo: 700 × 700 within the margin, so the photo is twice that.
        val drawing = CropGeometry.photo(canvas, 1f, crop, Viewport(), cropping = 0f)
        assertRect(Rect(-550f, 50f, 850f, 1450f), drawing)
        assertRect(Rect(150f, 50f, 850f, 750f), CropGeometry.frame(drawing, crop))

        val halfway = CropGeometry.photo(canvas, 1f, crop, Viewport(), cropping = 0.5f)
        assertRect(Rect(-200f, 50f, 850f, 1100f), halfway)
    }

    @Test
    fun `a touch takes the corner near it before an edge, an edge only without a ratio, and nothing inside`() {
        val frame = Rect(100f, 100f, 500f, 400f)

        assertEquals(CropHandle.TopLeft, CropGeometry.handleAt(frame, Offset(110f, 90f), REACH, cornersOnly = false))
        assertEquals(CropHandle.BottomRight, CropGeometry.handleAt(frame, Offset(520f, 410f), REACH, false))
        assertEquals(CropHandle.BottomRight, CropGeometry.handleAt(frame, Offset(495f, 395f), REACH, false))
        assertEquals(CropHandle.TopRight, CropGeometry.handleAt(frame, Offset(495f, 105f), REACH, false))
        assertEquals(CropHandle.Top, CropGeometry.handleAt(frame, Offset(300f, 110f), REACH, cornersOnly = false))
        assertEquals(CropHandle.Left, CropGeometry.handleAt(frame, Offset(90f, 250f), REACH, cornersOnly = false))
        assertNull(CropGeometry.handleAt(frame, Offset(300f, 110f), REACH, cornersOnly = true))
        assertNull(CropGeometry.handleAt(frame, Offset(300f, 250f), REACH, cornersOnly = false))
        assertNull(CropGeometry.handleAt(frame, Offset(700f, 250f), REACH, cornersOnly = false))
    }

    @Test
    fun `a frame whose spring swings past the photo or past its other side is still a frame on the photo`() {
        assertEquals(CropRect(0f, 0f, 0.5f, 1f), Rect(-0.1f, -0.02f, 0.5f, 1.05f).toCrop(aspect = 1f))

        // A photo twice as wide as tall: the least frame is a tenth of its height, a twentieth of its width.
        val whole = Rect(0f, 0f, 1f, 1f)
        for (small in listOf(Rect(0.95f, 0.9f, 1f, 1f), Rect(0f, 0f, 0.05f, 0.1f), Rect(0.5f, 0.5f, 0.55f, 0.6f))) {
            val swung = lerp(whole, small, 1.12f)
            val crop = swung.toCrop(aspect = 2f)
            assertEquals(0.05f, crop.width, TOLERANCE, "$swung became $crop")
            assertEquals(0.1f, crop.height, TOLERANCE, "$swung became $crop")
        }
    }

    @Test
    fun `a finger's move is a fraction of the photo as drawn`() {
        val moved = CropGeometry.fractions(Rect(0f, 0f, 800f, 400f), Offset(80f, -100f))

        assertEquals(0.1f, moved.x, TOLERANCE)
        assertEquals(-0.25f, moved.y, TOLERANCE)
    }

    @Test
    fun `the zoom stays between 1 and 4 times, and the photo moves no further than its own edges`() {
        val fitted = Size(800f, 700f)

        assertEquals(Viewport(), Viewport().zoomed(0.5f, Offset(100f, 100f), fitted))
        assertEquals(Viewport(4f, Offset(1200f, -1050f)), Viewport().zoomed(10f, Offset(5000f, -5000f), fitted))
        val closer = Viewport(1.5f, Offset(150f, 0f)).zoomed(4f / 3f, Offset.Zero, fitted)
        assertEquals(2f, closer.zoom, TOLERANCE)
        assertEquals(200f, closer.pan.x, TOLERANCE)
    }

    private fun photo(
        aspect: Float,
        view: Viewport,
    ) = CropGeometry.photo(canvas, aspect, Rect(0f, 0f, 1f, 1f), view, cropping = 1f)

    private fun assertRect(
        expected: Rect,
        actual: Rect,
    ) {
        assertEquals(expected.left, actual.left, TOLERANCE, "left")
        assertEquals(expected.top, actual.top, TOLERANCE, "top")
        assertEquals(expected.right, actual.right, TOLERANCE, "right")
        assertEquals(expected.bottom, actual.bottom, TOLERANCE, "bottom")
    }

    private companion object {
        const val MARGIN = 50f
        const val REACH = 24f
        const val TOLERANCE = 0.01f
    }
}
