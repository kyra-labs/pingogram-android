package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** [refusalOf]: what a chat's slow mode refuses, by how many messages go and whether the wait runs. */
class SlowModeRefusalTest {
    private val time = TestTimeSource()

    private fun slowMode(wait: Int = 0) =
        SlowMode(delaySeconds = 30, sendAllowedAt = if (wait == 0) null else time.markNow() + wait.seconds)

    @Test
    fun `no slow mode lets any number of messages go`() {
        val none: SlowMode? = null

        assertNull(none.refusalOf(CHAT, messages = 1))
        assertNull(none.refusalOf(CHAT, messages = 2))
        assertNull(none.refusalOf(CHAT, messages = 100))
    }

    @Test
    fun `one message goes while no wait runs`() {
        assertNull(slowMode().refusalOf(CHAT, messages = 1))
    }

    @Test
    fun `one message goes once the wait is over`() {
        val slowMode = slowMode(wait = 20)

        time += 20.seconds

        assertNull(slowMode.refusalOf(CHAT, messages = 1))
    }

    @Test
    fun `one message is refused during the wait, with the time left`() {
        val slowMode = slowMode(wait = 45)

        time += 5.seconds

        assertEquals(SlowModeRefusal.Waiting(CHAT, 40.seconds), slowMode.refusalOf(CHAT, messages = 1))
    }

    @Test
    fun `two messages are refused without a running wait`() {
        assertEquals(SlowModeRefusal.OneAtATime(CHAT), slowMode().refusalOf(CHAT, messages = 2))
    }

    @Test
    fun `two messages are refused as one at a time during the wait too`() {
        assertEquals(SlowModeRefusal.OneAtATime(CHAT), slowMode(wait = 45).refusalOf(CHAT, messages = 2))
    }

    private companion object {
        const val CHAT = 7L
    }
}
