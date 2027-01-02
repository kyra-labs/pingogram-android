package dev.kyralabs.pingogram.feature.calls

import dev.kyralabs.pingogram.core.common.result.DomainError
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What of a call reaches the hand that holds the phone ([moments]). */
class CallMomentTest {
    private val requesting = ActiveCall(userId = 1, callId = 7, isOutgoing = true, phase = CallPhase.Requesting)
    private val ringing = requesting.copy(phase = CallPhase.Ringing(reachedDevice = true))
    private val connected = requesting.copy(phase = CallPhase.Connected, connectedAtMillis = 5)
    private val incoming = ringing.copy(isOutgoing = false)

    @Test
    fun `a call that connects and that the other person ends has both moments, a reconnection none`() =
        runTest {
            val lost = connected.copy(phase = CallPhase.Reconnecting)

            assertEquals(
                listOf(CallMoment.Connected, CallMoment.Ended),
                moments(null, requesting, ringing, connected, lost, connected, connected.over(), null),
            )
            assertEquals(
                listOf(CallMoment.Ended),
                moments(connected, lost, lost.over(CallEndReason.Disconnected)),
            )
        }

    @Test
    fun `a call that the other person declines, or that cannot be made, ends too`() =
        runTest {
            assertEquals(listOf(CallMoment.Ended), moments(ringing, ringing.over(CallEndReason.Declined)))
            assertEquals(
                listOf(CallMoment.Ended),
                moments(requesting, requesting.over(CallEndReason.Failed(DomainError.Network))),
            )
        }

    @Test
    fun `nothing more once the user hung up, or the call goes on as a conference call`() =
        runTest {
            val hungUp = connected.copy(isHungUpHere = true)

            assertEquals(emptyList<CallMoment>(), moments(connected, hungUp, hungUp.over(), null))
            assertEquals(
                emptyList<CallMoment>(),
                moments(connected, connected.over(CallEndReason.UpgradedToGroupCall)),
            )
        }

    @Test
    fun `an incoming call nobody answered ends without a moment, an answered one has them`() =
        runTest {
            val answered = incoming.copy(phase = CallPhase.Connecting)

            assertEquals(emptyList<CallMoment>(), moments(incoming, incoming.over(CallEndReason.Missed), null))
            assertEquals(
                listOf(CallMoment.Connected, CallMoment.Ended),
                moments(incoming, answered, connected.copy(isOutgoing = false), connected.over()),
            )
        }

    @Test
    fun `a screen that comes back to a call finds it as it is`() =
        runTest {
            assertEquals(emptyList<CallMoment>(), moments(connected, connected.copy(isMuted = true)))
            assertEquals(emptyList<CallMoment>(), moments(connected.over(), null))
        }

    @Test
    fun `a voice chat connects and ends as a call does, unless the user leaves or ends it, or it is a live story`() =
        runTest {
            val joining = ActiveGroupCall(chatId = -1, groupCallId = 9, phase = GroupCallPhase.Joining)
            val joined = joining.copy(phase = GroupCallPhase.Connected, connectedAtMillis = 5)
            val ended = joined.copy(phase = GroupCallPhase.Ended(GroupCallEndReason.Ended))
            val left = joined.copy(phase = GroupCallPhase.Ended(GroupCallEndReason.Left), isLeftHere = true)
            val calls = listOf(joining, joined, ended)

            assertEquals(
                listOf(CallMoment.Connected, CallMoment.Ended),
                flowOf(*calls.toTypedArray()).moments().toList(),
            )
            assertEquals(emptyList<CallMoment>(), flowOf(joined, left).moments().toList())
            assertEquals(emptyList<CallMoment>(), flowOf(joined, ended.copy(isLeftHere = true)).moments().toList())
            assertEquals(
                emptyList<CallMoment>(),
                flowOf(*calls.map { it.copy(isLiveStory = true) }.toTypedArray()).moments().toList(),
            )
        }

    private suspend fun moments(vararg calls: ActiveCall?): List<CallMoment> = flowOf(*calls).moments().toList()

    private fun ActiveCall.over(reason: CallEndReason = CallEndReason.HungUp) = copy(phase = CallPhase.Ended(reason))
}
