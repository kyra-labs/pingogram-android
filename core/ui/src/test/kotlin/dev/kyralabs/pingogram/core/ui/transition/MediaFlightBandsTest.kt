package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Rect
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A frame's visible rectangle is split around the conversation's message area into whole-pixel rectangles that do not
 * overlap: the part inside at alpha 1 and up to four parts outside at the scrim's alpha; empty ones are left out.
 */
class MediaFlightBandsTest {
    private val bands = MediaFlightBands()

    private fun set(
        visible: Rect,
        viewport: Rect?,
        outside: Float,
    ) = bands.set(MutableRect(visible.left, visible.top, visible.right, visible.bottom), viewport, outside)

    private fun edges(index: Int): List<Float> = bands.rects[index].let { listOf(it.left, it.top, it.right, it.bottom) }

    @Test
    fun `without a viewport one band covers the visible rect grown to whole pixels at alpha 1`() {
        set(Rect(10.4f, 20.6f, 310.2f, 420.7f), null, 0.4f)

        assertEquals(1, bands.count)
        assertEquals(listOf(10f, 20f, 311f, 421f), edges(0))
        assertEquals(1f, bands.alphas[0])
    }

    @Test
    fun `an outside alpha of 1 or more takes one band even with a viewport`() {
        set(Rect(0f, 0f, 400f, 800f), Rect(0f, 200f, 400f, 600f), 1f)

        assertEquals(1, bands.count)
        assertEquals(listOf(0f, 0f, 400f, 800f), edges(0))
        assertEquals(1f, bands.alphas[0])
    }

    @Test
    fun `a visible rect wholly inside the viewport takes one band at alpha 1 and no empty ones`() {
        set(Rect(50f, 250f, 350f, 550f), Rect(0f, 200f, 400f, 600f), 0.4f)

        assertEquals(1, bands.count)
        assertEquals(listOf(50f, 250f, 350f, 550f), edges(0))
        assertEquals(1f, bands.alphas[0])
    }

    @Test
    fun `bars above and below take the inside at alpha 1 and two outside bands at the scrim's alpha`() {
        set(Rect(50f, 100f, 350f, 700f), Rect(0f, 200f, 400f, 600f), 0.4f)

        assertEquals(3, bands.count)
        assertEquals(listOf(50f, 200f, 350f, 600f), edges(0))
        assertEquals(listOf(50f, 100f, 350f, 200f), edges(1))
        assertEquals(listOf(50f, 600f, 350f, 700f), edges(2))
        assertEquals(listOf(1f, 0.4f, 0.4f), bands.alphas.copyOf(3).toList())
    }

    @Test
    fun `a viewport narrower on the left takes a left band`() {
        set(Rect(0f, 100f, 400f, 500f), Rect(150f, 0f, 400f, 800f), 0.3f)

        assertEquals(2, bands.count)
        assertEquals(listOf(150f, 100f, 400f, 500f), edges(0))
        assertEquals(listOf(0f, 100f, 150f, 500f), edges(1))
        assertEquals(0.3f, bands.alphas[1])
    }

    @Test
    fun `a visible rect around the viewport on every side takes all five bands`() {
        set(Rect(0f, 0f, 400f, 800f), Rect(100f, 200f, 300f, 600f), 0.5f)

        assertEquals(5, bands.count)
        assertEquals(listOf(100f, 200f, 300f, 600f), edges(0))
        assertEquals(listOf(0f, 0f, 400f, 200f), edges(1))
        assertEquals(listOf(0f, 600f, 400f, 800f), edges(2))
        assertEquals(listOf(0f, 200f, 100f, 600f), edges(3))
        assertEquals(listOf(300f, 200f, 400f, 600f), edges(4))
        assertEquals(listOf(1f, 0.5f, 0.5f, 0.5f, 0.5f), bands.alphas.toList())
    }

    @Test
    fun `an outside alpha of 0 takes only the inside band`() {
        set(Rect(0f, 0f, 400f, 800f), Rect(100f, 200f, 300f, 600f), 0f)

        assertEquals(1, bands.count)
        assertEquals(listOf(100f, 200f, 300f, 600f), edges(0))
        assertEquals(1f, bands.alphas[0])
    }

    @Test
    fun `a visible rect wholly outside the viewport takes outside bands only`() {
        set(Rect(0f, 0f, 100f, 100f), Rect(200f, 200f, 300f, 300f), 0.5f)

        assertEquals(1, bands.count)
        assertEquals(0.5f, bands.alphas[0])
        assertEquals(listOf(0f, 0f, 100f, 100f), edges(0))
    }

    @Test
    fun `a visible rect wholly outside the viewport takes no band at an outside alpha of 0`() {
        set(Rect(0f, 0f, 100f, 100f), Rect(200f, 200f, 300f, 300f), 0f)

        assertEquals(0, bands.count)
    }

    @Test
    fun `bands never overlap and tile the visible rect grown to whole pixels`() {
        val viewport = Rect(100.3f, 200.6f, 300.4f, 600.2f)
        val visibles =
            listOf(
                Rect(0.5f, 0.5f, 400.5f, 800.5f),
                Rect(120f, 250f, 280f, 500f),
                Rect(50.2f, 100.7f, 350.9f, 700.1f),
                Rect(0f, 0f, 100f, 100f),
                Rect(150f, 100f, 250f, 700f),
                Rect(0f, 300f, 400f, 400f),
                Rect(301f, 601f, 399f, 799f),
            )
        for (visible in visibles) {
            for (outside in listOf(0.2f, 0.9f)) {
                set(visible, viewport, outside)
                assertTiles(visible, "$visible at $outside")
            }
        }
    }

    private fun assertTiles(
        visible: Rect,
        what: String,
    ) {
        val left = floor(visible.left).toInt()
        val top = floor(visible.top).toInt()
        val right = ceil(visible.right).toInt()
        val bottom = ceil(visible.bottom).toInt()
        val covered = Array(bottom - top) { IntArray(right - left) }
        for (index in 0 until bands.count) {
            val rect = bands.rects[index]
            assertTrue(rect.left % 1f == 0f && rect.top % 1f == 0f && rect.right % 1f == 0f && rect.bottom % 1f == 0f)
            for (y in rect.top.toInt() until rect.bottom.toInt()) {
                for (x in rect.left.toInt() until rect.right.toInt()) covered[y - top][x - left]++
            }
        }
        for (row in covered) for (count in row) assertEquals(1, count, "every pixel once: $what")
    }

    @Test
    fun `fractional viewport edges are rounded to whole pixels`() {
        set(Rect(0f, 0f, 400f, 800f), Rect(10.6f, 20.4f, 300.4f, 400.6f), 0.5f)

        assertEquals(listOf(11f, 20f, 300f, 401f), edges(0))
        assertEquals(listOf(0f, 0f, 400f, 20f), edges(1))
        assertEquals(listOf(0f, 401f, 400f, 800f), edges(2))
    }

    @Test
    fun `shared is false for a disjoint part and the intersection otherwise`() {
        set(Rect(0f, 0f, 400f, 800f), Rect(0f, 200f, 400f, 600f), 0.5f)
        val into = MutableRect(0f, 0f, 0f, 0f)

        assertFalse(bands.shared(0, MutableRect(0f, 0f, 400f, 150f), null, into))
        assertTrue(bands.shared(0, MutableRect(100f, 100f, 300f, 400f), null, into))
        assertEquals(listOf(100f, 200f, 300f, 400f), listOf(into.left, into.top, into.right, into.bottom))
        // Touching only along an edge shares no pixel.
        assertFalse(bands.shared(0, MutableRect(0f, 0f, 400f, 200f), null, into))
    }

    @Test
    fun `shared honours the bounds`() {
        set(Rect(0f, 0f, 400f, 800f), Rect(0f, 200f, 400f, 600f), 0.5f)
        val into = MutableRect(0f, 0f, 0f, 0f)
        val part = MutableRect(0f, 0f, 400f, 800f)

        assertTrue(bands.shared(0, part, MutableRect(50f, 300f, 150f, 900f), into))
        assertEquals(listOf(50f, 300f, 150f, 600f), listOf(into.left, into.top, into.right, into.bottom))
        assertFalse(bands.shared(0, part, MutableRect(50f, 650f, 150f, 900f), into))
    }

    @Test
    fun `a rectangle turned inside out takes no band, with a viewport or without`() {
        // A flight far past its bubble: right of left, bottom above top.
        set(Rect(300f, 500f, 100f, 250f), Rect(0f, 200f, 400f, 600f), 0.4f)
        assertEquals(0, bands.count)

        set(Rect(300f, 500f, 100f, 250f), null, 0.4f)
        assertEquals(0, bands.count)

        set(Rect(300f, 250f, 100f, 500f), Rect(0f, 200f, 400f, 600f), 0f)
        assertEquals(0, bands.count)
    }

    @Test
    fun `an empty rectangle takes no band`() {
        set(Rect(120f, 300f, 120f, 300f), Rect(0f, 200f, 400f, 600f), 0.4f)
        assertEquals(0, bands.count)

        set(Rect(120f, 300f, 120f, 500f), Rect(0f, 200f, 400f, 600f), 0.4f)
        assertEquals(0, bands.count)
    }
}
