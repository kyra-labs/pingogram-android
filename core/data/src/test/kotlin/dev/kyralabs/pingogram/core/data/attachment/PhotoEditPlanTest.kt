package dev.kyralabs.pingogram.core.data.attachment

import android.graphics.Rect
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PixelSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * [photoEditPlan]: what is decoded, at which sample, and where it goes, for every EXIF orientation. Robolectric for
 * `android.graphics.Rect`; API 34, as `AndroidMediaProcessorTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoEditPlanTest {
    private val topRightStrip = PhotoEdit(crop = CropRect(0.5f, 0f, 1f, 0.25f))

    @Test
    fun `only the stored pixels under the crop are decoded, whatever the photo's orientation`() {
        val upright = photoEditPlan(ImageInfo(800, 600, Orientation.Normal), topRightStrip, 4096)
        assertEquals(Rect(400, 0, 800, 150), upright.region)
        // Stored a quarter turn anticlockwise of upright (600 × 800): the upright top right is the stored top left.
        val turned = photoEditPlan(ImageInfo(800, 600, Orientation(90, mirrored = false)), topRightStrip, 4096)
        assertEquals(Rect(0, 0, 200, 300), turned.region)
        assertEquals(PixelSize(300, 200), turned.output)
        // Mirrored as well, before the turn: the stored top right.
        val transverse = photoEditPlan(ImageInfo(800, 600, Orientation(90, mirrored = true)), topRightStrip, 4096)
        assertEquals(Rect(600, 0, 800, 300), transverse.region)
    }

    @Test
    fun `the plan maps the stored corners of the crop to the output's corners`() {
        for (rotation in listOf(0, 90, 180, 270)) {
            for (mirrored in listOf(false, true)) {
                val plan = photoEditPlan(ImageInfo(800, 600, Orientation(rotation, mirrored)), topRightStrip, 4096)
                val (x, y) = plan.region.left.toFloat() to plan.region.top.toFloat()
                val (right, bottom) = plan.region.right.toFloat() to plan.region.bottom.toFloat()
                val corners = listOf(x to y, right to bottom).map { (cx, cy) -> plan.toOutput.mapX(cx, cy) }
                val expected = listOf(0f, plan.output.width.toFloat())
                assertEquals("$rotation $mirrored", expected, corners.sorted().map { it.roundToInt().toFloat() })
            }
        }
    }

    @Test
    fun `a 50 MP photo decodes at the sample that keeps the output sharp`() {
        val fiftyMegapixels = ImageInfo(8160, 6120, Orientation(90, mirrored = false))
        val original = photoEditPlan(fiftyMegapixels, PhotoEdit(), 4096)
        assertEquals(PixelSize(3072, 4096), original.output)
        assertEquals(1, original.sampleSize)
        assertEquals(2, photoEditPlan(fiftyMegapixels, PhotoEdit(), 2560).sampleSize)
        val quarter = photoEditPlan(fiftyMegapixels, PhotoEdit(crop = CropRect(0f, 0f, 0.5f, 0.5f)), 2560)
        assertEquals(1, quarter.sampleSize)
        assertEquals(Rect(0, 3060, 4080, 6120), quarter.region)
    }

    @Test
    fun `bands cover the crop's rows once, each within the pixel budget`() {
        val bands = bandRows(top = 100, bottom = 6100, width = 8000, sampleSize = 2, maxPixels = 1 shl 20)
        assertEquals(100 to 6100, bands.first().first to bands.last().second)
        bands.zipWithNext { a, b -> assertEquals(a.second, b.first) }
        bands.forEach { (top, bottom) -> assertTrue((bottom - top) / 2 * 4000 <= 1 shl 20) }
        assertEquals(listOf(0 to 1), bandRows(0, 1, 50_000, 1, 10))
    }
}
