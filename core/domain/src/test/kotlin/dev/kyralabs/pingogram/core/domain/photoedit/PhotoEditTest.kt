package dev.kyralabs.pingogram.core.domain.photoedit

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** [PhotoEdit]'s geometry: the one matrix the editor's screen and `core:data` both draw through. */
class PhotoEditTest {
    private val source = PixelSize(400, 300)

    // The crop is 200 × 240 px, so a turned picture has its sides swapped and every corner is told apart.
    private val crop = CropRect(0.25f, 0.1f, 0.75f, 0.9f)
    private val big = 10_000

    private enum class Corner { TopLeft, TopRight, BottomRight, BottomLeft }

    private val tl = Corner.TopLeft
    private val tr = Corner.TopRight
    private val br = Corner.BottomRight
    private val bl = Corner.BottomLeft

    /** Where the crop's corners, in this order, end up in the output. */
    private fun corners(edit: PhotoEdit): List<Corner> {
        val matrix = edit.matrix(source, big)
        val output = edit.outputSize(source, big)
        val x = floatArrayOf(crop.left, crop.right, crop.right, crop.left).map { it * source.width }
        val y = floatArrayOf(crop.top, crop.top, crop.bottom, crop.bottom).map { it * source.height }
        return x.indices.map { i -> corner(matrix.mapX(x[i], y[i]), matrix.mapY(x[i], y[i]), output) }
    }

    private fun corner(
        x: Float,
        y: Float,
        output: PixelSize,
    ): Corner {
        val left = near(x, 0f)
        val top = near(y, 0f)
        check(left || near(x, output.width.toFloat())) { "x $x is on no edge of $output" }
        check(top || near(y, output.height.toFloat())) { "y $y is on no edge of $output" }
        return when {
            top && left -> tl
            top -> tr
            left -> bl
            else -> br
        }
    }

    private fun near(
        a: Float,
        b: Float,
    ) = kotlin.math.abs(a - b) < 0.01f

    private fun edit(
        turns: Int,
        flipped: Boolean,
    ) = PhotoEdit(crop = crop, quarterTurns = turns, flipped = flipped)

    @Test
    fun `each counter-clockwise turn moves the crop's corners one place round`() {
        assertEquals(listOf(tl, tr, br, bl), corners(edit(0, flipped = false)))
        assertEquals(listOf(bl, tl, tr, br), corners(edit(1, flipped = false)))
        assertEquals(listOf(br, bl, tl, tr), corners(edit(2, flipped = false)))
        assertEquals(listOf(tr, br, bl, tl), corners(edit(3, flipped = false)))
    }

    @Test
    fun `a flip mirrors the source left to right before it is turned`() {
        assertEquals(listOf(tr, tl, bl, br), corners(edit(0, flipped = true)))
        assertEquals(listOf(tl, bl, br, tr), corners(edit(1, flipped = true)))
        assertEquals(listOf(bl, br, tr, tl), corners(edit(2, flipped = true)))
        assertEquals(listOf(br, tr, tl, bl), corners(edit(3, flipped = true)))
    }

    @Test
    fun `an odd number of turns swaps the output's sides`() {
        assertEquals(PixelSize(200, 240), edit(0, flipped = true).outputSize(source, big))
        assertEquals(PixelSize(240, 200), edit(1, flipped = false).outputSize(source, big))
        assertEquals(PixelSize(200, 240), edit(2, flipped = false).outputSize(source, big))
        assertEquals(PixelSize(240, 200), edit(3, flipped = true).outputSize(source, big))
    }

    @Test
    fun `mirroring flips what is seen left to right, whatever the turn`() {
        for (turns in 0..3) {
            for (flipped in listOf(false, true)) {
                val before = edit(turns, flipped)
                val after = before.mirrored()
                val mirror = mapOf(tl to tr, tr to tl, br to bl, bl to br)
                assertEquals(corners(before).map(mirror::getValue), corners(after), "turns $turns, flipped $flipped")
                assertEquals(before, after.mirrored())
            }
        }
    }

    @Test
    fun `the matrix maps the crop's centre to the output's centre and back`() {
        for (turns in 0..3) {
            val edit = edit(turns, flipped = turns % 2 == 0)
            val matrix = edit.matrix(source, big)
            val output = edit.outputSize(source, big)
            assertEquals(output.width / 2f, matrix.mapX(200f, 150f), 0.01f)
            assertEquals(output.height / 2f, matrix.mapY(200f, 150f), 0.01f)
            val back = matrix.inverted()
            assertEquals(123f, back.mapX(matrix.mapX(123f, 45f), matrix.mapY(123f, 45f)), 0.01f)
            assertEquals(45f, back.mapY(matrix.mapX(123f, 45f), matrix.mapY(123f, 45f)), 0.01f)
        }
    }

    @Test
    fun `crops at the edges reach the output's edges exactly`() {
        val photo = PixelSize(4000, 3000)
        val strip = PhotoEdit(crop = CropRect(0f, 0.95f, 1f, 1f))
        assertEquals(PixelSize(4000, 150), strip.outputSize(photo, 4096))
        val matrix = strip.matrix(photo, 4096)
        assertEquals(0f, matrix.mapY(0f, 2850f), 0.01f)
        assertEquals(150f, matrix.mapY(4000f, 3000f), 0.01f)
        val corner = PhotoEdit(crop = CropRect(0.9f, 0.9f, 1f, 1f), quarterTurns = 2)
        val turned = corner.matrix(photo, 4096)
        assertEquals(0f, turned.mapX(4000f, 3000f), 0.01f)
        assertEquals(0f, turned.mapY(4000f, 3000f), 0.01f)
        assertEquals(PixelSize(1, 1), PhotoEdit(crop = CropRect(0f, 0f, 1e-5f, 1e-5f)).outputSize(photo, 4096))
    }

    @Test
    fun `an edited original fits the 4096 cap, turned or not, and is never enlarged`() {
        val fiftyMegapixels = PixelSize(8160, 6120)
        assertEquals(PixelSize(4096, 3072), PhotoEdit().mirrored().outputSize(fiftyMegapixels, 4096))
        assertEquals(PixelSize(3072, 4096), PhotoEdit(quarterTurns = 1).outputSize(fiftyMegapixels, 4096))
        assertEquals(PixelSize(2560, 1920), PhotoEdit(quarterTurns = 2).outputSize(fiftyMegapixels, 2560))
        val small = PhotoEdit(crop = CropRect(0f, 0f, 0.25f, 0.5f))
        assertEquals(PixelSize(2040, 3060), small.outputSize(fiftyMegapixels, 4096))
        assertEquals(0.512f, PhotoEdit().matrix(PixelSize(8000, 6000), 4096).mapX(1f, 0f), 1e-4f)
    }

    @Test
    fun `only an edit that changes nothing is the identity`() {
        assertTrue(PhotoEdit().isIdentity)
        assertEquals(PhotoMatrix.IDENTITY, PhotoEdit().matrix(source, big))
        val values = floatArrayOf(0f, 1f, 0f, -1f, 0f, 400f, 0f, 0f, 1f)
        assertArrayEquals(values, PhotoEdit(quarterTurns = 1).matrix(source, big).values())
        assertFalse(PhotoEdit().turnedCounterClockwise().isIdentity)
        assertFalse(PhotoEdit().mirrored().isIdentity)
        assertFalse(PhotoEdit(crop = crop).isIdentity)
        var turned = PhotoEdit()
        repeat(4) { turned = turned.turnedCounterClockwise() }
        assertTrue(turned.isIdentity)
    }

    @Test
    fun `out of range values are refused`() {
        assertThrows<IllegalArgumentException> { PhotoEdit(quarterTurns = 4) }
        assertThrows<IllegalArgumentException> { CropRect(0.5f, 0f, 0.5f, 1f) }
        assertThrows<IllegalArgumentException> { CropRect(0f, 0f, 1.1f, 1f) }
    }
}
