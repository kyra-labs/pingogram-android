package dev.kyralabs.pingogram.feature.chat.ui.player

import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.model.DeviceAccount
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** When nothing of an account may play on any more ([accountEnds]): it logs out, or another account becomes active. */
class PlaybackAccountTest {
    private fun accounts(vararg active: Int) =
        active.map { slot -> listOf(DeviceAccount(0, null, 0, slot == 0), DeviceAccount(1, null, 0, slot == 1)) }

    @Test
    fun `logging out or TDLib closing ends it, the sign-in steps before do not`() =
        runTest {
            val steps = flowOf(AuthStep.Ready, AuthStep.LoggingOut, AuthStep.Closed)

            assertEquals(2, accountEnds(steps, emptyFlow()).toList().size)
        }

    @Test
    fun `another account becoming active ends it, the accounts changing otherwise do not`() =
        runTest {
            val accounts = flowOf(*accounts(0, 0, 1).toTypedArray())

            assertEquals(1, accountEnds(emptyFlow(), accounts).toList().size)
        }
}
