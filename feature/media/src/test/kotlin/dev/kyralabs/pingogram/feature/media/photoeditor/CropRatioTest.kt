package dev.kyralabs.pingogram.feature.media.photoeditor

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The crop ratios: wide, tall with "Portrait", the photo's own, or none. */
class CropRatioTest {
    @Test
    fun `ratios are wide unless portrait swaps them, and the photo's own for original`() {
        assertEquals(1.5f, CropRatio.ThreeTwo.aspect(photoAspect = 0.75f, portrait = false)!!, TOLERANCE)
        assertEquals(9f / 16f, CropRatio.SixteenNine.aspect(photoAspect = 0.75f, portrait = true)!!, TOLERANCE)
        assertEquals(0.75f, CropRatio.Original.aspect(photoAspect = 0.75f, portrait = true)!!, TOLERANCE)
        assertEquals(1f, CropRatio.Square.aspect(photoAspect = 0.75f, portrait = true)!!, TOLERANCE)
        assertNull(CropRatio.Free.aspect(photoAspect = 0.75f, portrait = false))
        assertTrue(CropRatio.FourThree.portraitSwaps)
        assertFalse(CropRatio.Square.portraitSwaps)
        assertFalse(CropRatio.Original.portraitSwaps)
    }

    private companion object {
        const val TOLERANCE = 1e-4f
    }
}
