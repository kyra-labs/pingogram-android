package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A media bubble's container is painted only where its media leaves the bubble uncovered. */
class MediaPlacementTest {
    private val bubble = IntSize(400, 600)

    @Test
    fun `media filling the bubble leaves nothing to paint`() {
        assertEquals(emptyList<IntRect>(), partsAround(bubble, IntRect(0, 0, 400, 600)))
    }

    @Test
    fun `under a header, the row above the media`() {
        assertEquals(listOf(IntRect(0, 0, 400, 80)), partsAround(bubble, IntRect(0, 80, 400, 600)))
    }

    @Test
    fun `above a caption, the row below the media`() {
        assertEquals(listOf(IntRect(0, 450, 400, 600)), partsAround(bubble, IntRect(0, 0, 400, 450)))
    }

    @Test
    fun `between a header and a caption, both rows`() {
        assertEquals(
            listOf(IntRect(0, 0, 400, 80), IntRect(0, 450, 400, 600)),
            partsAround(bubble, IntRect(0, 80, 400, 450)),
        )
    }

    @Test
    fun `media narrower than the bubble, the strip beside it, at the end it leaves free`() {
        // Left to right, the media is placed at the start; right to left, at the right.
        assertEquals(listOf(IntRect(360, 80, 400, 450)), partsAround(bubble, IntRect(0, 80, 360, 450)).drop(2))
        assertEquals(listOf(IntRect(0, 80, 40, 450)), partsAround(bubble, IntRect(40, 80, 400, 450)).drop(2))
    }

    @Test
    fun `before the media is placed, the whole bubble`() {
        assertEquals(listOf(IntRect(0, 0, 400, 600)), partsAround(bubble, IntRect.Zero))
    }

    @Test
    fun `media reaching past the bubble is cut to it`() {
        assertEquals(listOf(IntRect(0, 0, 400, 80)), partsAround(bubble, IntRect(-10, 80, 420, 700)))
    }
}
