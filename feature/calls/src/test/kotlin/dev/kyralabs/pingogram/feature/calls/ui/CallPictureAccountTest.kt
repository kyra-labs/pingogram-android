package dev.kyralabs.pingogram.feature.calls.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.feature.calls.ActiveCall
import dev.kyralabs.pingogram.feature.calls.ActiveGroupCall
import dev.kyralabs.pingogram.feature.calls.CallIds
import dev.kyralabs.pingogram.feature.calls.CallPhase
import dev.kyralabs.pingogram.feature.calls.GroupCallPhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** [callPictureAccount]: when a call's screens name the call's account for their pictures. */
class CallPictureAccountTest {
    private val groupCall = MutableStateFlow<ActiveGroupCall?>(null)
    private val call = MutableStateFlow<ActiveCall?>(null)
    private val activeSlot = MutableStateFlow(0)
    private val isDemo = MutableStateFlow(false)
    private val account = callPictureAccount(groupCall, call, activeSlot, isDemo)

    @Test
    fun `a voice chat names its account once another one shows, and none again back in its own`() =
        runTest {
            groupCall.value = ActiveGroupCall(100, 5, GroupCallPhase.Connected, slot = 0)

            account.test {
                assertNull(awaitItem())

                activeSlot.value = 1
                assertEquals(0, awaitItem())

                activeSlot.value = 0
                assertNull(awaitItem())
            }
        }

    @Test
    fun `a call names its account while another one shows`() =
        runTest {
            call.value = ActiveCall(42, CallIds.of(1, 7), isOutgoing = false, CallPhase.Connected)

            account.test { assertEquals(1, awaitItem()) }
        }

    @Test
    fun `an account's call names its account while the demo shows, which is no account's`() =
        runTest {
            call.value = ActiveCall(42, CallIds.of(0, 7), isOutgoing = false, CallPhase.Connected)
            isDemo.value = true

            account.test { assertEquals(0, awaitItem()) }
        }

    @Test
    fun `the demo's call and no call name none`() =
        runTest {
            account.test {
                assertNull(awaitItem())

                isDemo.value = true
                call.value = ActiveCall(42, CallIds.of(CallIds.DEMO_SLOT, 7), isOutgoing = false, CallPhase.Connected)
                expectNoEvents()
            }
        }
}
