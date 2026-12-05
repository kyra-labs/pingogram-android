package dev.kyralabs.pingogram.core.ui.trace

import org.junit.Assert.assertEquals
import org.junit.Test

/** [FirstChange]: once per stop, at the first value composed after it that is not the one held before. */
class FirstChangeTest {
    private var marks = 0
    private val change = FirstChange { marks++ }

    @Test
    fun `nothing is marked before the first stop`() {
        change.applied(Any())
        change.applied(Any())

        assertEquals(0, marks)
    }

    @Test
    fun `after a stop, the held value composed again is not a change`() {
        val held = Any()
        change.applied(held)
        change.stopped()
        change.applied(held)

        assertEquals(0, marks)
    }

    @Test
    fun `after a stop, only the first new value is marked`() {
        change.applied(Any())
        change.stopped()
        change.applied(Any())
        change.applied(Any())

        assertEquals(1, marks)
    }

    @Test
    fun `each stop is marked again`() {
        change.applied(Any())
        repeat(2) {
            change.stopped()
            change.applied(Any())
        }

        assertEquals(2, marks)
    }

    @Test
    fun `values are told apart by identity, not equality`() {
        change.applied(listOf(1))
        change.stopped()
        change.applied(listOf(1))

        assertEquals(1, marks)
    }
}
