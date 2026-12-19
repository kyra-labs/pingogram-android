package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.MutableRect
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A frame's corners are clipped in one, two or four parts of one radius each, on whole pixels that grow outward from
 * the visible rectangle and tile it without a gap; radii under the rest threshold are square and none exceeds half the
 * shorter side.
 */
class MediaFlightCornerPartsTest {
    private val parts = MediaFlightCornerParts()

    @Test
    fun `equal radii take one part whose clip is the visible rect grown to whole pixels`() {
        set(28f, 28f, 28f, 28f)
        assertEquals(1, parts.count)
        assertEquals(listOf(10f, 20f, 311f, 421f), edges(0))
        assertEquals(28f, parts.radii[0])
    }

    @Test
    fun `a grouped bubble's two pairs split on one whole pixel line`() {
        set(28f, 28f, 4f, 4f)
        assertEquals(2, parts.count)
        assertEquals(221f, parts.clips[0].bottom)
        assertEquals(221f, parts.clips[1].top)
        assertArrayEquals(floatArrayOf(28f, 4f), parts.radii.copyOf(2))
    }

    @Test
    fun `left and right pairs split on one whole pixel vertical line`() {
        set(28f, 4f, 4f, 28f)
        assertEquals(2, parts.count)
        assertEquals(160f, parts.clips[0].right)
        assertEquals(160f, parts.clips[1].left)
        assertArrayEquals(floatArrayOf(28f, 4f), parts.radii.copyOf(2))
    }

    @Test
    fun `diagonal and distinct radii take four parts in corner order that tile the grown rect`() {
        for (radii in listOf(floatArrayOf(28f, 4f, 28f, 4f), floatArrayOf(28f, 12f, 4f, 12f))) {
            set(*radii)
            assertEquals(4, parts.count)
            assertArrayEquals(radii, parts.radii, "radii of ${radii.toList()}")
            val a = parts.clips[0]
            val b = parts.clips[1]
            val c = parts.clips[2]
            val d = parts.clips[3]
            assertEquals(listOf(10f, 20f), listOf(a.left, a.top))
            assertEquals(listOf(311f, 20f), listOf(b.right, b.top))
            assertEquals(listOf(311f, 421f), listOf(c.right, c.bottom))
            assertEquals(listOf(10f, 421f), listOf(d.left, d.bottom))
            assertEquals(listOf(a.right, a.bottom), listOf(b.left, d.top))
            assertEquals(listOf(a.right, a.bottom), listOf(c.left, c.top))
            assertEquals(301f * 401f, parts.clips.sumOf { it.area().toDouble() }.toFloat())
        }
    }

    @Test
    fun `radii under the rest threshold count as square`() {
        set(0.4f, 0.4f, 0.4f, 0.4f)
        assertEquals(1, parts.count)
        assertEquals(0f, parts.radii[0])
    }

    @Test
    fun `a radius is capped to half the shorter side`() {
        parts.set(MutableRect(0f, 0f, 100f, 40f), floatArrayOf(28f, 28f, 28f, 28f))
        assertEquals(1, parts.count)
        assertEquals(20f, parts.radii[0])
    }

    @Test
    fun `an instance reused for fewer parts reports only those`() {
        set(28f, 4f, 28f, 4f)
        set(28f, 28f, 28f, 28f)
        assertEquals(1, parts.count)
    }

    private fun set(vararg corners: Float) = parts.set(visible(), corners)

    private fun edges(part: Int) = parts.clips[part].let { listOf(it.left, it.top, it.right, it.bottom) }

    private fun MutableRect.area() = width * height

    private companion object {
        fun visible() = MutableRect(10.4f, 20.6f, 310.2f, 420.9f)
    }
}
