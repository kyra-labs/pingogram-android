package dev.kyralabs.pingogram.feature.chat.ui.gif

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The size a GIF's video is shown at, and how its surface is scaled to crop it to the bubble's box. */
class GifCropTest {
    @Test
    fun `a video is shown at its coded size`() {
        assertEquals(IntSize(640, 360), videoDisplaySize(640, 360))
    }

    @Test
    fun `a quarter turn either way swaps the sides`() {
        listOf(90, 270, -90, 450).forEach {
            assertEquals("rotation $it", IntSize(360, 640), videoDisplaySize(640, 360, rotation = it))
        }
    }

    @Test
    fun `no turn and a half turn keep the sides`() {
        listOf(0, 180, 360).forEach {
            assertEquals("rotation $it", IntSize(640, 360), videoDisplaySize(640, 360, rotation = it))
        }
    }

    @Test
    fun `pixels that are not square widen the video`() {
        assertEquals(IntSize(960, 576), videoDisplaySize(720, 576, sarWidth = 4, sarHeight = 3))
    }

    @Test
    fun `the pixels' shape counts before the turn`() {
        assertEquals(IntSize(576, 960), videoDisplaySize(720, 576, rotation = 90, sarWidth = 4, sarHeight = 3))
    }

    @Test
    fun `a missing pixel ratio means square pixels`() {
        assertEquals(IntSize(720, 576), videoDisplaySize(720, 576, sarWidth = 4, sarHeight = 0))
        assertEquals(IntSize(720, 576), videoDisplaySize(720, 576, sarWidth = 0, sarHeight = 3))
    }

    @Test
    fun `there is no display size without a coded size`() {
        assertNull(videoDisplaySize(0, 360))
        assertNull(videoDisplaySize(640, 0))
        assertNull(videoDisplaySize(-640, 360))
        assertNull(videoDisplaySize(640, -360, rotation = 90))
    }

    @Test
    fun `a video of the box's shape is not transformed`() {
        assertNull(gifCropTransform(IntSize(1280, 720), IntSize(640, 360)))
    }

    @Test
    fun `a video less than a pixel off the box's shape is not transformed`() {
        // Covering at its own shape would take it 0.8 px past the box.
        assertNull(gifCropTransform(IntSize(1000, 999), IntSize(806, 806)))
        assertNull(gifCropTransform(IntSize(999, 1000), IntSize(806, 806)))
    }

    @Test
    fun `an unknown size is not transformed`() {
        assertNull(gifCropTransform(null, IntSize(806, 360)))
        assertNull(gifCropTransform(IntSize(0, 500), IntSize(806, 360)))
        assertNull(gifCropTransform(IntSize(500, 0), IntSize(806, 360)))
        assertNull(gifCropTransform(IntSize(500, 500), IntSize.Zero))
    }

    @Test
    fun `a video wider than the box keeps its shape and is cropped at both sides`() {
        assertCovers(video = IntSize(4000, 400), box = IntSize(806, 360), width = 3600f, height = 360f)
    }

    @Test
    fun `a video taller than the box keeps its shape and is cropped at top and bottom`() {
        assertCovers(video = IntSize(400, 4000), box = IntSize(806, 1080), width = 806f, height = 8060f)
    }

    @Test
    fun `a 16 to 9 video in a square box is cropped at both sides`() {
        assertCovers(video = IntSize(1280, 720), box = IntSize(900, 900), width = 1600f, height = 900f)
    }

    /** [video]'s transform in [box] shows it [width] × [height], its own shape, about the box's middle. */
    private fun assertCovers(
        video: IntSize,
        box: IntSize,
        width: Float,
        height: Float,
    ) {
        val matrix: Matrix = checkNotNull(gifCropTransform(video, box))
        val middle = Offset(box.width / 2f, box.height / 2f)
        val start = matrix.map(Offset.Zero)
        val end = matrix.map(Offset(box.width.toFloat(), box.height.toFloat()))
        val mapped = end - start

        assertEquals(middle.x, matrix.map(middle).x, TOLERANCE)
        assertEquals(middle.y, matrix.map(middle).y, TOLERANCE)
        assertEquals(width, mapped.x, TOLERANCE)
        assertEquals(height, mapped.y, TOLERANCE)
        assertEquals(video.width.toFloat() / video.height, mapped.x / mapped.y, RATIO_TOLERANCE)
        assertTrue("covers the box", start.x <= TOLERANCE && start.y <= TOLERANCE)
        // As far past one edge as past the other.
        assertEquals(-start.x, end.x - box.width, TOLERANCE)
        assertEquals(-start.y, end.y - box.height, TOLERANCE)
    }

    private companion object {
        const val TOLERANCE = 0.5f
        const val RATIO_TOLERANCE = 0.01f
    }
}
