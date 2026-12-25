package dev.kyralabs.pingogram.core.domain.model

import dev.kyralabs.pingogram.core.common.result.DomainError
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class SendingStateTest {
    private val clock = TestTimeSource()

    @Test
    fun `a failed message without a time to wait for can be sent again at once`() {
        val failed = SendingState.Failed(DomainError.Network, canRetry = true, retryAt = null)

        assertTrue(failed.canRetryNow)
    }

    @Test
    fun `a failed message can be sent again from its deadline on, not before`() {
        val failed = SendingState.Failed(DomainError.Network, canRetry = true, retryAt = clock.markNow() + 30.seconds)

        assertFalse(failed.canRetryNow)
        clock += 30.seconds - 1.nanoseconds
        assertFalse(failed.canRetryNow)
        clock += 1.nanoseconds
        assertTrue(failed.canRetryNow)
    }

    @Test
    fun `a message that cannot be sent again never can, whatever the time`() {
        val failed = SendingState.Failed(DomainError.Network, canRetry = false, retryAt = clock.markNow() + 30.seconds)

        assertFalse(failed.canRetryNow)
        clock += 60.seconds
        assertFalse(failed.canRetryNow)
        assertFalse(failed.copy(retryAt = null).canRetryNow)
    }
}
