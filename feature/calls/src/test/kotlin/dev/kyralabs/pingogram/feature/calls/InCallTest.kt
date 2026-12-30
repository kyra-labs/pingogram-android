package dev.kyralabs.pingogram.feature.calls

import app.cash.turbine.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [inCall]: when the updater must wait, as an installation ends the app. */
class InCallTest {
    private val call = MutableStateFlow<ActiveCall?>(null)
    private val groupCall = MutableStateFlow<ActiveGroupCall?>(null)

    @Test
    fun `a call counts from its first ring to its end, a voice chat from joining to leaving`() =
        runTest {
            inCall(call, groupCall).test {
                assertFalse(awaitItem())

                call.value = ActiveCall(userId = 1, callId = 2, isOutgoing = false, phase = CallPhase.Ringing(false))
                assertTrue(awaitItem())
                call.value = null
                assertFalse(awaitItem())

                groupCall.value = ActiveGroupCall(chatId = 3, groupCallId = 4, phase = GroupCallPhase.Joining)
                assertTrue(awaitItem())
                groupCall.value = null
                assertFalse(awaitItem())
            }
        }
}
