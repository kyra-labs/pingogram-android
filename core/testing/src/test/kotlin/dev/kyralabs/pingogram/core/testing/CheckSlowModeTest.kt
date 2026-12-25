package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.domain.model.SlowModeRefusal
import dev.kyralabs.pingogram.core.domain.usecase.CheckSlowMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [CheckSlowMode]: which of several chats refuse what goes, asked at once and within its time limit. */
@OptIn(ExperimentalCoroutinesApi::class)
class CheckSlowModeTest {
    private val slowModes = FakeSlowModeRepository()
    private val check = CheckSlowMode(slowModes)
    private val slowMode = SlowMode(delaySeconds = 30, sendAllowedAt = null)

    @Test
    fun `every chat is asked`() =
        runTest {
            check.refusals(listOf(1, 2, 3), messages = 1)

            assertEquals(listOf(1L, 2L, 3L), slowModes.asked)
        }

    @Test
    fun `only the chats that refuse are returned`() =
        runTest {
            slowModes.slowModes[2] = slowMode
            slowModes.slowModes[3] = slowMode

            val refusals = check.refusals(listOf(1, 2, 3), messages = 2)

            assertEquals(listOf(SlowModeRefusal.OneAtATime(2), SlowModeRefusal.OneAtATime(3)), refusals)
        }

    @Test
    fun `answers that come at once take no time`() =
        runTest {
            slowModes.slowModes[1] = slowMode

            check.refusals(listOf(1, 2), messages = 2)

            assertEquals(0, currentTime)
        }

    @Test
    fun `a chat that never answers is let through after the limit`() =
        runTest {
            slowModes.unknown += 1

            val refusals = check.refusals(listOf(1), messages = 2)

            assertEquals(emptyList<SlowModeRefusal>(), refusals)
            assertEquals(LIMIT, currentTime)
        }

    @Test
    fun `a chat that never answers does not hide another chat's refusal`() =
        runTest {
            slowModes.unknown += 1
            slowModes.slowModes[2] = slowMode

            val refusals = check.refusals(listOf(1, 2), messages = 2)

            assertEquals(listOf(SlowModeRefusal.OneAtATime(2)), refusals)
            assertEquals(LIMIT, currentTime)
        }

    @Test
    fun `the chats are asked all at once, so their limits do not add up`() =
        runTest {
            slowModes.unknown += listOf(1L, 2L)

            check.refusals(listOf(1, 2), messages = 1)

            assertEquals(LIMIT, currentTime)
        }

    private companion object {
        const val LIMIT = 1_500L
    }
}
