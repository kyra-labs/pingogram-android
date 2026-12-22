package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Lines between the photo's fractions and the canvas, on a photo twice as wide as tall: every quarter turn with and
 * without the flip, back and forth; widths as fractions of the cropped picture; which lines the eraser meets.
 */
class StrokeSpaceTest {
    private val wide = Rect(0f, 0f, 200f, 100f)
    private val tall = Rect(0f, 0f, 100f, 200f)

    @Test
    fun `upright, a point stays where it is on the photo`() {
        assertOffset(Offset(100f, 50f), space().toCanvas(wide, 0.5f, 0.5f))
        assertOffset(Offset(20f, 10f), space().toCanvas(wide, 0.1f, 0.1f))
    }

    @Test
    fun `turned counter-clockwise, the photo's top left goes to the bottom left`() {
        val turned = space(PhotoEdit(quarterTurns = 1))

        assertOffset(Offset(0f, 200f), turned.toCanvas(tall, 0f, 0f))
        assertOffset(Offset(0f, 0f), turned.toCanvas(tall, 1f, 0f))
    }

    @Test
    fun `flipped, a point mirrors left to right, and the flip comes before the turn`() {
        assertOffset(Offset(150f, 50f), space(PhotoEdit(flipped = true)).toCanvas(wide, 0.25f, 0.5f))
        // Flipped, then turned once: (x, y) shows at (y, x) of the tall picture.
        assertOffset(Offset(10f, 50f), space(PhotoEdit(quarterTurns = 1, flipped = true)).toCanvas(tall, 0.25f, 0.1f))
    }

    @Test
    fun `every turn, flipped or not, maps a touch back to the point it shows`() {
        for (turns in 0..3) {
            for (flipped in listOf(false, true)) {
                val place = if (turns % 2 == 0) wide else tall
                val strokeSpace = space(PhotoEdit(quarterTurns = turns, flipped = flipped))
                val back = strokeSpace.toPhoto(place, strokeSpace.toCanvas(place, 0.3f, 0.7f))
                assertOffset(Offset(0.3f, 0.7f), back, "turns $turns, flipped $flipped")
            }
        }
    }

    @Test
    fun `a width is a fraction of the cropped picture's shorter side`() {
        val cropped = space(PhotoEdit(crop = CropRect(0f, 0f, 0.5f, 1f)))

        // The photo's left half is a square as tall as the photo, 100 px on the canvas: a tenth of its side is 10 px.
        // Uncropped, the shorter side is that same height.
        assertEquals(10f, cropped.widthOnCanvas(wide, 0.1f), TOLERANCE)
        assertEquals(0.1f, cropped.widthOfPixels(wide, 10f), TOLERANCE)
        assertEquals(10f, space().widthOnCanvas(wide, 0.1f), TOLERANCE)
    }

    @Test
    fun `the eraser meets a line within its reach and half the line's width, and a dot`() {
        // On the 200 × 100 canvas: a line from (20, 50) to (80, 50), 2 px wide, and a dot at (160, 20).
        val line = PhotoStroke(StrokeTool.Pen, color = -1, width = 0.02f, points = floatArrayOf(0.1f, 0.5f, 0.4f, 0.5f))
        val dot = PhotoStroke(StrokeTool.Marker, color = -1, width = 0.02f, points = floatArrayOf(0.8f, 0.2f))
        val strokes = listOf(line, dot)

        assertEquals(setOf(0), space().touched(wide, strokes, at(50f, 53f), at(50f, 53f), reach = 3f))
        assertEquals(emptySet<Int>(), space().touched(wide, strokes, at(50f, 55f), at(50f, 55f), reach = 3f))
        assertEquals(setOf(1), space().touched(wide, strokes, at(161f, 21f), at(161f, 21f), reach = 3f))
        assertEquals(setOf(0, 1), space().touched(wide, strokes, at(120f, 35f), at(120f, 35f), reach = 50f))
    }

    @Test
    fun `a fast flick meets a line between the points it was sampled at`() {
        // A 2 px line from (20, 50) to (80, 50); the finger is seen at (50, 30), then at (50, 70).
        val line = PhotoStroke(StrokeTool.Pen, color = -1, width = 0.02f, points = floatArrayOf(0.1f, 0.5f, 0.4f, 0.5f))
        val dot = PhotoStroke(StrokeTool.Pen, color = -1, width = 0.02f, points = floatArrayOf(0.5f, 0.5f))

        assertEquals(setOf(0), space().touched(wide, listOf(line), at(50f, 30f), at(50f, 70f), reach = 3f))
        assertEquals(setOf(0), space().touched(wide, listOf(dot), at(60f, 50f), at(140f, 50f), reach = 3f))
        assertEquals(emptySet<Int>(), space().touched(wide, listOf(line), at(90f, 30f), at(90f, 70f), reach = 3f))
    }

    private fun at(
        x: Float,
        y: Float,
    ) = Offset(x, y)

    private fun space(edit: PhotoEdit = PhotoEdit()) = StrokeSpace(edit, aspect = 2f)

    private fun assertOffset(
        expected: Offset,
        actual: Offset,
        message: String = "",
    ) {
        assertEquals(expected.x, actual.x, TOLERANCE, "x $message")
        assertEquals(expected.y, actual.y, TOLERANCE, "y $message")
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
