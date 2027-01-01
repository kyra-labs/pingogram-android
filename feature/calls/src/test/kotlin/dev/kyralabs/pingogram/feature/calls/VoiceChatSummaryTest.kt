package dev.kyralabs.pingogram.feature.calls

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.domain.model.ChatVideoChat
import dev.kyralabs.pingogram.core.ui.component.VoiceChatSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** [voiceChatSummary]: what a chat's voice chat bar and info page show of its voice chat. */
class VoiceChatSummaryTest {
    private val repository = FakeGroupCallRepository()
    private val current = MutableStateFlow<ActiveGroupCall?>(null)

    /** The account the chat's screens show. */
    private val account = GroupCallAccount(slot = 0, repository, FakeConferenceCallRepository(), titles = { "" })

    @Test
    fun `a chat's voice chat shows its count, then that the user is in it, then nothing once it ends`() =
        runTest {
            voiceChatSummary(CHAT_ID, account, current).test {
                assertEquals(VoiceChatSummary(3, isLiveStream = false, isJoined = false), awaitItem())

                current.value = ActiveGroupCall(CHAT_ID, CALL_ID, GroupCallPhase.Connected, slot = 0)
                assertEquals(VoiceChatSummary(3, isLiveStream = false, isJoined = true), awaitItem())

                repository.calls.value = mapOf(CALL_ID to groupCall().copy(isRtmpStream = true, participantCount = 40))
                assertEquals(VoiceChatSummary(40, isLiveStream = true, isJoined = true), awaitItem())

                repository.videoChats.value = emptyMap()
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `another account's call with the same id is not this chat's voice chat`() =
        runTest {
            current.value = ActiveGroupCall(CHAT_ID, CALL_ID, GroupCallPhase.Connected, slot = 1)

            voiceChatSummary(CHAT_ID, account, current).test {
                assertEquals(VoiceChatSummary(3, isLiveStream = false, isJoined = false), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a chat's screen asks the account shown when it asks, not the one shown at the app's start`() =
        runTest {
            val second = FakeGroupCallRepository()
            second.calls.value = mapOf(CALL_ID to groupCall().copy(participantCount = 9))
            var shown = account
            val accounts = GroupCallAccounts { shown }
            shown = GroupCallAccount(slot = 1, second, FakeConferenceCallRepository(), titles = { "" })

            shownVoiceChat(CHAT_ID, accounts, current).test {
                assertEquals(VoiceChatSummary(9, isLiveStream = false, isJoined = false), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a chat without a voice chat shows none`() =
        runTest {
            repository.videoChats.value = mapOf(1L to ChatVideoChat(CALL_ID, true, null))
            voiceChatSummary(CHAT_ID, account, current).test {
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
}
