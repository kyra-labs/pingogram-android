package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** [SlowMode.wait]: what is left of the wait, on the clock its deadline was marked on. */
class SlowModeTest {
    private val time = TestTimeSource()

    @Test
    fun `there is no wait without a deadline`() {
        assertEquals(Duration.ZERO, SlowMode(delaySeconds = 30, sendAllowedAt = null).wait)
    }

    @Test
    fun `the wait is the time left before the deadline`() {
        val slowMode = SlowMode(delaySeconds = 30, sendAllowedAt = time.markNow() + 10.seconds)

        assertEquals(10.seconds, slowMode.wait)
        time += 4.seconds
        assertEquals(6.seconds, slowMode.wait)
    }

    @Test
    fun `the wait is zero at the deadline and after it`() {
        val slowMode = SlowMode(delaySeconds = 30, sendAllowedAt = time.markNow() + 10.seconds)

        time += 10.seconds
        assertEquals(Duration.ZERO, slowMode.wait)
        time += 5.seconds
        assertEquals(Duration.ZERO, slowMode.wait)
    }
}
