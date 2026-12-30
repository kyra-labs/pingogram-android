package dev.kyralabs.pingogram.feature.chat.ui.attach

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * How the attach menu's options spread over its rows (owner decision 2026-12-29): as few rows as fit, of the same
 * length, only the last one shorter.
 */
class AttachRowsTest {
    /** The rows' lengths for [count] options where [capacity] fit a row. */
    private fun rows(
        count: Int,
        capacity: Int,
    ): List<Int> {
        val perRow = attachTilesPerRow(count, capacity)
        return if (perRow == 0) emptyList() else List(count) { it }.chunked(perRow).map { it.size }
    }

    @Test
    fun `eight options make two rows of four where five or seven fit`() {
        assertEquals(listOf(4, 4), rows(count = 8, capacity = 5))
        assertEquals(listOf(4, 4), rows(count = 8, capacity = 7))
    }

    @Test
    fun `seven options where five fit are four and three, the shorter row last`() {
        assertEquals(listOf(4, 3), rows(count = 7, capacity = 5))
    }

    @Test
    fun `options that fit one row stay in one row`() {
        assertEquals(listOf(7), rows(count = 7, capacity = 7))
        assertEquals(listOf(8), rows(count = 8, capacity = 12))
    }

    @Test
    fun `rows that are full stay full, with the rest in the last`() {
        assertEquals(listOf(3, 3, 2), rows(count = 8, capacity = 3))
        assertEquals(listOf(2, 2, 2, 2), rows(count = 8, capacity = 2))
    }

    @Test
    fun `one option is one row, and no option is none`() {
        assertEquals(listOf(1), rows(count = 1, capacity = 5))
        assertEquals(emptyList<Int>(), rows(count = 0, capacity = 5))
    }

    @Test
    fun `where not even one tile fits, each option has its row`() {
        assertEquals(listOf(1, 1, 1), rows(count = 3, capacity = 0))
    }

    @Test
    fun `as many tiles fit a row as its width holds with the gaps between them, and at least one`() {
        assertEquals(5, attachTileCapacity(width = 532, tile = 100, gap = 8))
        assertEquals(4, attachTileCapacity(width = 531, tile = 100, gap = 8))
        assertEquals(1, attachTileCapacity(width = 60, tile = 100, gap = 8))
        assertEquals(1, attachTileCapacity(width = 60, tile = 0, gap = 0))
    }
}
