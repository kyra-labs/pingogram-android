package dev.kyralabs.pingogram.core.domain.photoedit

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [StrokeThinning]: a finished stroke keeps only the points that show. */
class StrokeThinningTest {
    @Test
    fun `a straight line keeps only its ends`() {
        val line = FloatArray(200) { i -> if (i % 2 == 0) i / 200f else 0.5f }
        assertArrayEquals(floatArrayOf(0f, 0.5f, 0.99f, 0.5f), StrokeThinning.thin(line, 0.25f, 1000f, 1000f))
    }

    @Test
    fun `a corner stays, and wobbles under the tolerance go`() {
        val elbow = floatArrayOf(0f, 0f, 0.25f, 0.0001f, 0.5f, 0f, 0.5f, 0.5f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0.5f, 0f, 0.5f, 0.5f), StrokeThinning.thin(elbow, 0.25f, 1000f, 1000f))
    }

    @Test
    fun `the tolerance is measured on the picture as shown, wider than tall`() {
        val bump = floatArrayOf(0f, 0f, 0.5f, 0.001f, 1f, 0f)
        // 0.001 of a 100 px tall picture is 0.1 px: gone; of a 1000 px tall one, 1 px: kept.
        assertEquals(2, StrokeThinning.thin(bump, 0.25f, scaleX = 4000f, scaleY = 100f).size / 2)
        assertEquals(3, StrokeThinning.thin(bump, 0.25f, scaleX = 4000f, scaleY = 1000f).size / 2)
    }

    @Test
    fun `a closed loop keeps its shape`() {
        val square = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, 0f, 0f)
        assertArrayEquals(square, StrokeThinning.thin(square, 0.25f, 1000f, 1000f))
    }

    @Test
    fun `a dot or a single segment is kept as it is`() {
        val dot = floatArrayOf(0.3f, 0.4f)
        assertArrayEquals(dot, StrokeThinning.thin(dot, 0.25f))
        val segment = floatArrayOf(0f, 0f, 1f, 1f)
        assertArrayEquals(segment, StrokeThinning.thin(segment, 0.25f))
    }
}
