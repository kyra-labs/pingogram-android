package dev.kyralabs.pingogram.core.domain.photoedit

import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** [PhotoStroke] and [PhotoEdit.strokeMatrix]: lines drawn on a photo stay on what they were drawn over. */
class PhotoStrokeTest {
    private val photo = PixelSize(4000, 3000)

    private fun stroke(vararg points: Float) = PhotoStroke(StrokeTool.Pen, 0, 0.01f, points)

    @Test
    fun `a stroke stays on what it was drawn over after a later crop`() {
        // Drawn over the source pixel (2400, 1500); the photo is then cropped to its right half's middle and turned.
        val drawn = PhotoEdit(strokes = persistentListOf(stroke(0.6f, 0.5f)))
        val later = drawn.copy(crop = CropRect(0.5f, 0.25f, 1f, 0.75f)).turnedCounterClockwise().mirrored()
        for (edit in listOf(drawn, later, later.copy(crop = CropRect(0.55f, 0.45f, 0.65f, 0.55f)))) {
            val strokes = edit.strokeMatrix(photo, 4096)
            val pixels = edit.matrix(photo, 4096)
            assertEquals(pixels.mapX(2400f, 1500f), strokes.mapX(0.6f, 0.5f), 0.01f)
            assertEquals(pixels.mapY(2400f, 1500f), strokes.mapY(0.6f, 0.5f), 0.01f)
        }
        // The crop is 2000 × 1500. Turned, the point 400 px from its left and halfway down lands halfway across,
        // 400 px above the bottom; mirrored, still halfway across.
        val strokes = later.strokeMatrix(photo, 4096)
        assertEquals(750f, strokes.mapX(0.6f, 0.5f), 0.01f)
        assertEquals(1600f, strokes.mapY(0.6f, 0.5f), 0.01f)
    }

    @Test
    fun `a stroke's width follows the output's shorter side`() {
        val marker = PhotoStroke(StrokeTool.Marker, 0, 0.02f, floatArrayOf(0f, 0f))
        assertEquals(61.44f, marker.widthOn(PixelSize(4096, 3072)), 1e-3f)
        assertEquals(61.44f, marker.widthOn(PixelSize(3072, 4096)), 1e-3f)
    }

    @Test
    fun `strokes are equal by their content and make an edit`() {
        assertEquals(stroke(0.1f, 0.2f, 0.3f, 0.4f), stroke(0.1f, 0.2f, 0.3f, 0.4f))
        assertEquals(stroke(0.1f, 0.2f).hashCode(), stroke(0.1f, 0.2f).hashCode())
        assertNotEquals(stroke(0.1f, 0.2f), stroke(0.1f, 0.3f))
        assertEquals(2, stroke(0.1f, 0.2f, 0.3f, 0.4f).pointCount)
        assertFalse(PhotoEdit(strokes = persistentListOf(stroke(0f, 0f))).isIdentity)
    }

    @Test
    fun `a stroke without whole points or a width is refused`() {
        assertThrows<IllegalArgumentException> { stroke(0f) }
        assertThrows<IllegalArgumentException> { stroke() }
        assertThrows<IllegalArgumentException> { PhotoStroke(StrokeTool.Pen, 0, 0f, floatArrayOf(0f, 0f)) }
    }
}
