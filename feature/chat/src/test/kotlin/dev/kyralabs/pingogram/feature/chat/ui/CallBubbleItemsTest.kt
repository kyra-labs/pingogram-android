package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.CallDiscardReason
import dev.kyralabs.pingogram.core.domain.model.CallOutcome
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.ServiceAction
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.service
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Calls of a private chat as bubbles (`docs/DESIGN_SYSTEM.md` §6 "Call bubbles"): side, kind, outcome and length. */
@OptIn(ExperimentalCoroutinesApi::class)
class CallBubbleItemsTest : ChatViewModelHarness() {
    @Test
    fun `a call in a private chat is a bubble on its caller's side with its length`() =
        runTest {
            val viewModel =
                showing(
                    chat(),
                    history(
                        outgoingCall(1, ServiceAction.Call(false, 65, CallDiscardReason.HungUp)),
                        service(2, ServiceAction.Call(true, 1477, CallDiscardReason.HungUp), chatId = PRIVATE_CHAT),
                    ),
                )

            val calls = viewModel.items.filterIsInstance<ChatItem.Service>().associate { it.id to it.call }
            val outgoing = requireNotNull(calls.getValue(1L))
            assertTrue(outgoing.isOutgoing)
            assertFalse(outgoing.isVideo)
            assertEquals(CallOutcome.Answered, outgoing.outcome)
            assertEquals("1:05", outgoing.duration)
            assertTrue(outgoing.time.isNotBlank())
            val incoming = requireNotNull(calls.getValue(2L))
            assertFalse(incoming.isOutgoing)
            assertTrue(incoming.isVideo)
            assertEquals("24:37", incoming.duration)
        }

    @Test
    fun `a call nobody answered shows how it went and no length`() =
        runTest {
            val viewModel =
                showing(
                    chat(),
                    history(
                        service(1, ServiceAction.Call(false, 0, CallDiscardReason.Missed), chatId = PRIVATE_CHAT),
                        outgoingCall(2, ServiceAction.Call(false, 0, CallDiscardReason.Missed)),
                        outgoingCall(3, ServiceAction.Call(true, 0, CallDiscardReason.Declined)),
                    ),
                )

            val calls = viewModel.items.filterIsInstance<ChatItem.Service>().associate { it.id to it.call }
            assertEquals(CallOutcome.Missed, calls.getValue(1L)?.outcome)
            assertEquals(CallOutcome.Cancelled, calls.getValue(2L)?.outcome)
            assertEquals(CallOutcome.Declined, calls.getValue(3L)?.outcome)
            assertTrue(calls.values.all { it?.duration == null })
        }

    @Test
    fun `a group's call message stays a pill`() =
        runTest {
            val viewModel =
                showing(groupChat, history(service(1, ServiceAction.Call(false, 60, CallDiscardReason.HungUp))))

            assertNull(
                viewModel.items
                    .filterIsInstance<ChatItem.Service>()
                    .single()
                    .call,
            )
        }

    @Test
    fun `the outcome follows the discard reason and the side, as the call history words it`() {
        fun outcome(
            reason: CallDiscardReason,
            duration: Int,
            isOutgoing: Boolean,
        ) = ServiceAction.Call(isVideo = false, duration = duration, discardReason = reason).outcome(isOutgoing)

        assertEquals(CallOutcome.Answered, outcome(CallDiscardReason.HungUp, 10, isOutgoing = false))
        assertEquals(CallOutcome.Answered, outcome(CallDiscardReason.Disconnected, 10, isOutgoing = true))
        assertEquals(CallOutcome.Declined, outcome(CallDiscardReason.Declined, 0, isOutgoing = true))
        assertEquals(CallOutcome.Declined, outcome(CallDiscardReason.Declined, 0, isOutgoing = false))
        assertEquals(CallOutcome.Missed, outcome(CallDiscardReason.Missed, 0, isOutgoing = false))
        assertEquals(CallOutcome.Cancelled, outcome(CallDiscardReason.Missed, 0, isOutgoing = true))
        assertEquals(CallOutcome.Missed, outcome(CallDiscardReason.HungUp, 0, isOutgoing = false))
        assertEquals(CallOutcome.Cancelled, outcome(CallDiscardReason.HungUp, 0, isOutgoing = true))
    }

    private fun outgoingCall(
        id: Long,
        action: ServiceAction.Call,
    ) = message(
        id,
        PRIVATE_CHAT,
        MessageSender.User(ME),
        isOutgoing = true,
        content = MessageContent.Service(action),
    )
}
