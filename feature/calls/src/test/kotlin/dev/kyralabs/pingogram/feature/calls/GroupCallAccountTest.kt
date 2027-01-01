package dev.kyralabs.pingogram.feature.calls

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ConferenceTarget
import dev.kyralabs.pingogram.core.domain.model.GroupCallParticipant
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.feature.calls.engine.CallMediaState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Whose TDLib a voice chat or conference call asks, with two accounts on the device
 * (`docs/adr/0031-multiple-accounts.md`): the account it was joined from, until it ends.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupCallAccountTest {
    /** One account's group calls, conference calls and chat titles; [slot] null for the demo. */
    private class Account(
        slot: Int?,
        title: String,
    ) {
        val groupCalls = FakeGroupCallRepository()
        val conferences = FakeConferenceCallRepository()
        val present = MutableStateFlow(true)
        val parts = GroupCallAccount(slot, groupCalls, conferences, { title }, present)

        /** What was asked of this account's TDLib, in short. */
        val asked: List<String>
            get() =
                groupCalls.started.map { "start" } +
                    groupCalls.joins.map { "join" } +
                    groupCalls.liveStoryJoins.map { "watch" } +
                    groupCalls.mutes.map { "mute ${it.isMuted}" } +
                    groupCalls.left.map { "leave" } +
                    conferences.creates.map { "create" } +
                    conferences.joins.map { "join conference" } +
                    conferences.invites.map { "invite" }
    }

    private val first = Account(slot = 0, title = "First account's chat")
    private val second = Account(slot = 1, title = "Second account's chat")
    private val demo = Account(slot = null, title = "The demo's chat")
    private val engine = FakeCallEngine()
    private val system = FakeCallSystem()
    private val line = CallLine()

    /** The account the screens show; the manager asks which it is each time something starts. */
    private var shown = first
    private var timesAsked = 0

    private fun TestScope.manager() =
        GroupCallManager(
            { slot ->
                timesAsked++
                if (slot == null) shown.parts else listOf(first, second).first { it.parts.slot == slot }.parts
            },
            engine,
            system,
            FakeCallForeground(),
            FakeCallClock(),
            line,
            { FakeNetworkRepository() },
            backgroundScope,
        )

    private fun TestScope.join(manager: GroupCallManager): JoinResult? {
        var result: JoinResult? = null
        launchNow { result = manager.join(CHAT_ID) }
        runCurrent()
        return result
    }

    @Test
    fun `after a switch of accounts, joining a voice chat asks the account now shown and names its chat`() =
        runTest {
            val manager = manager()
            shown = second

            join(manager)

            assertEquals(emptyList<String>() to listOf("join"), first.asked to second.asked)
            assertEquals(
                "Second account's chat",
                system.calls
                    .single()
                    .request.displayName,
            )
            assertEquals(1, manager.call.value?.slot)
        }

    @Test
    fun `a voice chat keeps its account when the user switches accounts during it`() =
        runTest {
            val manager = manager()
            join(manager)
            first.groupCalls.participant(self())
            runCurrent()
            shown = second

            manager.setMuted(false)
            runCurrent()
            manager.leave()
            runCurrent()

            assertEquals(listOf("join", "mute false", "leave"), first.asked)
            assertEquals(emptyList<String>(), second.asked)
            assertEquals(0, manager.call.value?.slot)
        }

    @Test
    fun `the same chat or group call id in the other account is another call, not this one`() =
        runTest {
            val manager = manager()
            assertEquals(JoinResult.Joining, join(manager))
            assertEquals(JoinResult.Joining, join(manager))
            shown = second

            assertEquals(JoinResult.Busy, join(manager))
            assertEquals(JoinResult.Busy, manager.joinLiveStory(CHAT_ID, CALL_ID))
            assertEquals(emptyList<String>(), second.asked)
        }

    @Test
    fun `a live story is this one only in the account it is watched from`() =
        runTest {
            val manager = manager()
            launchNow { manager.joinLiveStory(CHAT_ID, LIVE_CALL_ID) }
            runCurrent()
            assertEquals(JoinResult.Joining, manager.joinLiveStory(CHAT_ID, LIVE_CALL_ID))
            shown = second

            assertEquals(JoinResult.Busy, manager.joinLiveStory(CHAT_ID, LIVE_CALL_ID))
            assertEquals(listOf("watch") to emptyList<String>(), first.asked to second.asked)
        }

    @Test
    fun `starting a voice chat takes the account once, for the start and the join`() =
        runTest {
            val manager = manager()

            launchNow { manager.startVoiceChat(CHAT_ID) }
            runCurrent()

            assertEquals(1, timesAsked)
            assertEquals(listOf("start", "join"), first.asked)
        }

    @Test
    fun `a conference call is joined and invited to through the account now shown`() =
        runTest {
            val manager = manager()
            shown = second

            launchNow { manager.joinConference(ConferenceTarget.Link(CONFERENCE_LINK)) }
            runCurrent()
            second.groupCalls.calls.value = mapOf(CONFERENCE_CALL_ID to groupCall())
            engine.groupSessions
                .single()
                .state.value = CallMediaState.Connected
            runCurrent()
            manager.invite(listOf(7L))

            assertEquals(emptyList<String>() to listOf("join conference", "invite"), first.asked to second.asked)
        }

    @Test
    fun `a call of an account in the background becomes a conference call of that account`() =
        runTest {
            val manager = manager()
            val call = Any()
            line.take(call)

            launchNow { manager.startConference(from = call, muted = false, slot = 1) }
            runCurrent()

            assertEquals(emptyList<String>() to listOf("create"), first.asked to second.asked)
            assertEquals(1, manager.call.value?.slot)
        }

    @Test
    fun `signing out of its account ends a voice chat, and asks no account anything more`() =
        runTest {
            val manager = manager()
            join(manager)
            val session = engine.groupSessions.single()
            shown = second

            first.present.value = false
            runCurrent()

            val ended = manager.call.value?.phase as GroupCallPhase.Ended
            assertEquals(GroupCallEndReason.Failed(DomainError.Unauthorized), ended.reason)
            assertTrue(session.closed)
            assertFalse(line.isBusy)
            assertEquals(listOf("join") to emptyList<String>(), first.asked to second.asked)
            assertEquals(Outcome.Failure(DomainError.NotFound), manager.invite(listOf(7L)))
        }

    @Test
    fun `the demo's voice chat asks the demo, names no account, and ends when the demo is left`() =
        runTest {
            val manager = manager()
            shown = demo

            join(manager)
            assertEquals(listOf("join"), demo.asked)
            assertEquals(null, manager.call.value?.slot)
            assertEquals(GroupCallPhase.Joining, manager.call.value?.phase)

            demo.present.value = false
            runCurrent()

            assertTrue(manager.call.value?.phase is GroupCallPhase.Ended)
            assertEquals(emptyList<String>(), first.asked)
        }

    private fun self() =
        GroupCallParticipant(
            participant = MessageSender.User(SELF_ID),
            audioSourceId = FakeGroupCallSession.AUDIO_SOURCE,
            bio = "",
            isCurrentUser = true,
            isSpeaking = false,
            isHandRaised = false,
            isMutedForAllUsers = false,
            isMutedForCurrentUser = false,
            canUnmuteSelf = false,
            canBeMutedForAllUsers = false,
            canBeUnmutedForAllUsers = false,
            order = "1",
        )
}
