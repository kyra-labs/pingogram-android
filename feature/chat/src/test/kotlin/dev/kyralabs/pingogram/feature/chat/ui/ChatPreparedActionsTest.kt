package dev.kyralabs.pingogram.feature.chat.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FoundEvent
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.TextFindings
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [ChatViewModel]'s message actions after a tap that may still become a double tap (`REQUIREMENTS.md` FR-C6): TDLib
 * and the device are asked at once ([ChatEvent.PrepareMessageActions]), and the sheet shows with
 * [ChatEvent.ShowMessageActions], or never ([ChatEvent.ForgetMessageActions]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatPreparedActionsTest : ChatViewModelHarness() {
    private fun TestScope.chatOfTwo(): ChatViewModel {
        users.setUsers(user(ADA, firstName = "Ada", lastName = "Lovelace"))
        chats.setChats(chat())
        messages.setHistory(PRIVATE_CHAT, history(message(1), message(2)))
        return viewModel()
    }

    private val ChatViewModel.sheet get() = state.messageActions

    @Test
    fun `a tap asks at once and shows nothing, and the sheet needs no second answer`() =
        runViewModelTest {
            val viewModel = chatOfTwo()

            send(viewModel, ChatEvent.PrepareMessageActions(1))
            assertEquals(listOf(1L), messageActions.propertyRequests)
            assertEquals(listOf(1L), messageActions.reactionRequests)
            assertNull(viewModel.sheet)

            // Nothing answers any more.
            messageActions.onProperties = { CompletableDeferred<Nothing>().await() }
            send(viewModel, ChatEvent.ShowMessageActions(1))
            assertEquals(1L, viewModel.sheet?.messageId)
            assertEquals(listOf(1L), messageActions.propertyRequests)
        }

    @Test
    fun `answers that come after the wait open the sheet as they come`() =
        runViewModelTest {
            val answer = CompletableDeferred<Unit>()
            messageActions.onProperties = {
                answer.await()
                Outcome.Success(FakeMessageActionRepository.ALL_ALLOWED)
            }
            val viewModel = chatOfTwo()

            send(viewModel, ChatEvent.PrepareMessageActions(1), ChatEvent.ShowMessageActions(1))
            assertNull(viewModel.sheet)
            answer.complete(Unit)
            runCurrent()

            assertEquals(1L, viewModel.sheet?.messageId)
            assertEquals(listOf(1L), messageActions.propertyRequests)
        }

    @Test
    fun `a tap that opens nothing leaves nothing behind, and the next one asks again`() =
        runViewModelTest {
            val viewModel = chatOfTwo()

            send(viewModel, ChatEvent.PrepareMessageActions(1), ChatEvent.ForgetMessageActions(1))
            assertNull(viewModel.sheet)
            send(viewModel, ChatEvent.ShowMessageActions(1))

            assertEquals(1L, viewModel.sheet?.messageId)
            assertEquals(listOf(1L, 1L), messageActions.propertyRequests)
        }

    @Test
    fun `a long press on another message shows that one`() =
        runViewModelTest {
            val viewModel = chatOfTwo()

            send(viewModel, ChatEvent.PrepareMessageActions(1), ChatEvent.ShowMessageActions(2))
            assertEquals(2L, viewModel.sheet?.messageId)

            // The first tap's bubble leaves the list only now.
            send(viewModel, ChatEvent.ForgetMessageActions(1))
            assertEquals(2L, viewModel.sheet?.messageId)
        }

    @Test
    fun `a failure is told only where the sheet was to open`() =
        runViewModelTest {
            messageActions.onProperties = { Outcome.Failure(DomainError.NotFound) }
            val viewModel = chatOfTwo()

            viewModel.effects.test {
                send(viewModel, ChatEvent.PrepareMessageActions(1), ChatEvent.ForgetMessageActions(1))
                send(viewModel, ChatEvent.PrepareMessageActions(1))
                expectNoEvents()
                send(viewModel, ChatEvent.ShowMessageActions(1))
                assertEquals(ChatEffect.ShowError(DomainError.NotFound), awaitItem())
            }
        }

    @Test
    fun `what the device found during the wait is in the sheet from the start`() =
        runViewModelTest {
            val words = "Friday at 19:00"
            textFinder.findings[words] = TextFindings(FoundEvent(START, isAllDay = false), address = null)
            users.setUsers(user(ADA, firstName = "Ada", lastName = "Lovelace"))
            chats.setChats(chat())
            messages.setHistory(PRIVATE_CHAT, history(message(1, content = MessageContent.Text(text(words), null))))
            val viewModel = viewModel()

            send(viewModel, ChatEvent.PrepareMessageActions(1))
            viewModel.uiState.test {
                assertNull(awaitItem().messageActions)
                viewModel.onEvent(ChatEvent.ShowMessageActions(1))
                assertTrue(MessageAction.AddToCalendar in awaitItem().messageActions!!.actions)
                expectNoEvents()
            }
        }

    @Test
    fun `a message deleted during the wait opens no menu and says nothing, though TDLib knew of it first`() =
        runViewModelTest {
            messageActions.onProperties = { Outcome.Failure(DomainError.NotFound) }
            val viewModel = chatOfTwo()

            viewModel.effects.test {
                send(viewModel, ChatEvent.PrepareMessageActions(1))
                messages.setHistory(PRIVATE_CHAT, history(message(2)))
                send(viewModel, ChatEvent.ShowMessageActions(1))

                assertNull(viewModel.sheet)
                expectNoEvents()
            }
        }

    @Test
    fun `a message edited during the wait opens the menu of its new version`() =
        runViewModelTest {
            val words = "Friday at 19:00"
            textFinder.findings[words] = TextFindings(FoundEvent(START, isAllDay = false), address = null)
            val viewModel = chatOfTwo()

            send(viewModel, ChatEvent.PrepareMessageActions(1))
            val edited = message(1, content = MessageContent.Text(text(words), null))
            messages.setHistory(PRIVATE_CHAT, history(edited, message(2)))
            messageActions.onProperties = {
                Outcome.Success(FakeMessageActionRepository.ALL_ALLOWED.copy(canBeForwarded = false))
            }
            send(viewModel, ChatEvent.ShowMessageActions(1))

            val sheet = viewModel.sheet!!
            assertEquals(1L, sheet.messageId)
            assertTrue(MessageAction.AddToCalendar in sheet.actions)
            assertFalse(MessageAction.Forward in sheet.actions)
            assertEquals(listOf(1L, 1L), messageActions.propertyRequests)
        }

    @Test
    fun `a message pinned during the wait offers to unpin it, without asking again`() =
        runViewModelTest {
            val viewModel = chatOfTwo()

            send(viewModel, ChatEvent.PrepareMessageActions(1))
            messages.setHistory(PRIVATE_CHAT, history(message(1).copy(isPinned = true), message(2)))
            send(viewModel, ChatEvent.ShowMessageActions(1))

            assertTrue(MessageAction.Unpin in viewModel.sheet!!.actions)
            assertEquals(listOf(1L), messageActions.propertyRequests)
        }

    private companion object {
        const val START = 1_763_665_200_000L
    }
}
