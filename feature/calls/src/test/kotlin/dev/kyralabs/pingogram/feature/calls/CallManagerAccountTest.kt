package dev.kyralabs.pingogram.feature.calls

import dev.kyralabs.pingogram.core.common.result.Outcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Which account an outgoing call belongs to from the tap on (`docs/adr/0031-multiple-accounts.md`). */
@OptIn(ExperimentalCoroutinesApi::class)
class CallManagerAccountTest {
    private val repository = FakeCallRepository()

    /** The slot of the account the screens show; null while the demo shows. */
    private var shownSlot: Int? = 0

    /** The account each name was asked of (`CallerNames`), by user. */
    private val namesAsked = mutableListOf<Pair<Int?, Long>>()

    private fun TestScope.manager() =
        CallManager(
            repository,
            { shownSlot },
            FakeCallEngine(),
            FakeCallSystem(),
            FakeCallForeground(),
            FakeCallTones(),
            FakeCallClock(),
            { slot, userId -> "Ada".also { namesAsked += slot to userId } },
            { FakeNetworkRepository() },
            CallLine(),
            { error("No conference calls in these tests") },
            backgroundScope,
        ).also {
            it.start()
            runCurrent()
        }

    @Test
    fun `an outgoing call is its starting account's before Telegram created it, also after a switch`() =
        runTest {
            repository.startGate = CompletableDeferred()
            shownSlot = 1
            val manager = manager()
            backgroundScope.launchNow { manager.startCall(42) }
            assertEquals(null to 1, manager.call.value?.callId to manager.call.value?.slot)

            shownSlot = 0
            manager.setMuted(true)

            assertEquals(true to 1, manager.call.value?.isMuted to manager.call.value?.slot)
        }

    @Test
    fun `an outgoing call is named from the account it goes out from`() =
        runTest {
            repository.startGate = CompletableDeferred()
            shownSlot = 1
            val manager = manager()
            backgroundScope.launchNow { manager.startCall(42) }
            shownSlot = 0
            runCurrent()

            assertEquals(1 to 42L, namesAsked.single())
        }

    @Test
    fun `once Telegram created an outgoing call, its id names its account`() =
        runTest {
            repository.startResult = Outcome.Success(CallIds.of(slot = 2, tdlibId = 3))
            shownSlot = 1
            val manager = manager()
            backgroundScope.launchNow { manager.startCall(42) }
            runCurrent()

            assertEquals(2, manager.call.value?.slot)
        }

    @Test
    fun `a call started in the demo names no account`() =
        runTest {
            repository.startGate = CompletableDeferred()
            shownSlot = null
            val manager = manager()
            backgroundScope.launchNow { manager.startCall(42) }

            assertEquals(null, manager.call.value?.slot)
        }
}
