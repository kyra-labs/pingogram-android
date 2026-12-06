package dev.kyralabs.pingogram.feature.chats.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** [ShownRowsTrace]: the chat list's first and last visible row and its number of rows, as trace counters. */
class ShownRowsTraceTest {
    @Test
    fun `sets the first and last visible row and the number of rows`() {
        val counters = mutableListOf<Pair<String, Long>>()

        ShownRowsTrace.set(first = 12, last = 21, total = 400) { name, value -> counters += name to value }

        assertEquals(
            listOf("chatList.firstVisible" to 12L, "chatList.lastVisible" to 21L, "chatList.items" to 400L),
            counters,
        )
    }

    @Test
    fun `an empty list sets -1 for the rows it does not show`() {
        val counters = mutableMapOf<String, Long>()

        ShownRowsTrace.set(first = -1, last = -1, total = 0) { name, value -> counters[name] = value }

        assertEquals(
            mapOf("chatList.firstVisible" to -1L, "chatList.lastVisible" to -1L, "chatList.items" to 0L),
            counters,
        )
    }
}
