package dev.kyralabs.pingogram.core.ui.trace

import org.junit.Assert.assertEquals
import org.junit.Test

/** [FirstChange]: once per stop, at the first value composed after it that is not the one held before. */
class FirstChangeTest {
    private var marks = 0
    private val change = FirstChange { marks++ }

    @Test
    fun `nothing is marked before the first stop`() {
        change.composed(Any())
        change.composed(Any())

        assertEquals(0, marks)
    }

    @Test
    fun `after a stop, the held value composed again is not a change`() {
        val held = Any()
        change.composed(held)
        change.stopped()
        change.composed(held)

        assertEquals(0, marks)
    }

    @Test
    fun `after a stop, only the first new value is marked`() {
        change.composed(Any())
        change.stopped()
        change.composed(Any())
        change.composed(Any())

        assertEquals(1, marks)
    }

    @Test
    fun `each stop is marked again`() {
        change.composed(Any())
        repeat(2) {
            change.stopped()
            change.composed(Any())
        }

        assertEquals(2, marks)
    }

    @Test
    fun `values are told apart by identity, not equality`() {
        change.composed(listOf(1))
        change.stopped()
        change.composed(listOf(1))

        assertEquals(1, marks)
    }
}
