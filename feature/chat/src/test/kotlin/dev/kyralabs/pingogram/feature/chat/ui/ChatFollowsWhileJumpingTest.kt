package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [ChatViewModel] while a jump loads: its messages are in the history before the load returns, and until then the
 * conversation keeps what it showed last. However the jump ends, and whoever else loads messages of the chat, the
 * conversation goes on following it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatFollowsWhileJumpingTest : ChatViewModelHarness() {
    /** What each load around a message, or of the newest ones, waits for, in turn. */
    private val loads = mutableListOf<CompletableDeferred<Outcome<Unit>>>()

    private fun page(ids: LongRange): ChatHistory =
        history(*ids.map { message(it) }.toTypedArray(), reachedStart = false)

    private val ChatViewModel.ids get() = bubbles.map { it.id }

    /** The chat with messages [SHOWN], of which [ON_SCREEN] are on screen; from now on, loads wait. */
    private fun TestScope.opened(): ChatViewModel {
        val viewModel = showing(chat(), page(SHOWN))
        send(viewModel, ChatEvent.Started, ChatEvent.MessagesVisible(ON_SCREEN.toSet()))
        messages.onLoadAround = { _, _ -> CompletableDeferred<Outcome<Unit>>().also { loads += it }.await() }
        messages.onLoadNewest = { CompletableDeferred<Outcome<Unit>>().also { loads += it }.await() }
        return viewModel
    }

    /** The history changes to [history], in place of the loaded messages if [replaces]. */
    private fun TestScope.change(
        history: ChatHistory,
        replaces: Boolean = false,
    ) {
        if (replaces) messages.replaceHistory(PRIVATE_CHAT, history) else messages.setHistory(PRIVATE_CHAT, history)
        runCurrent()
    }

    private fun TestScope.end(
        load: Int,
        result: Outcome<Unit> = Outcome.Success(Unit),
    ) {
        loads[load].complete(result)
        runCurrent()
    }

    /** A message that comes now shows. */
    private fun TestScope.assertFollows(viewModel: ChatViewModel) {
        val loaded = messages.histories.value.getValue(PRIVATE_CHAT)
        val new = loaded.messages.first().id + 1
        change(loaded.copy(messages = (listOf(message(new)) + loaded.messages).toImmutableList()))
        assertEquals(new, viewModel.ids.first())
    }

    @Test
    fun `what the conversation showed last stays until the new messages have their place, not what it opened with`() =
        runViewModelTest {
            val viewModel = opened()
            val before = viewModel.anchor
            send(viewModel, ChatEvent.OpenReply(FAR_BACK))
            change(page(SHOWN.first - 5..SHOWN.last + 1))
            val shown = viewModel.ids
            assertEquals((SHOWN.first - 5..SHOWN.last + 1).reversed().toList(), shown)

            change(page(AROUND), replaces = true)
            assertEquals(shown, viewModel.ids)
            assertEquals(before, viewModel.anchor)

            end(load = 0)
            assertEquals(AROUND.reversed().toList(), viewModel.ids)
            assertEquals(AnchorTarget.Message(FAR_BACK), viewModel.anchor.target)
            assertFollows(viewModel)
        }

    @Test
    fun `after a jump that failed`() =
        runViewModelTest {
            val viewModel = opened()
            send(viewModel, ChatEvent.OpenReply(FAR_BACK))

            end(load = 0, FAILED)

            assertFollows(viewModel)
        }

    @Test
    fun `after a jump that a loaded message's cancelled`() =
        runViewModelTest {
            val viewModel = opened()
            send(viewModel, ChatEvent.OpenReply(FAR_BACK), ChatEvent.OpenReply(SHOWN.first))

            assertEquals(AnchorTarget.Message(SHOWN.first), viewModel.anchor.target)
            assertFollows(viewModel)
        }

    @Test
    fun `a jump that another one replaced leaves the messages to that one`() =
        runViewModelTest {
            val viewModel = opened()
            send(viewModel, ChatEvent.OpenReply(FAR_BACK), ChatEvent.ShowNewest)

            // The load of the first one ends up in the history all the same.
            change(page(AROUND), replaces = true)
            assertEquals(SHOWN.reversed().toList(), viewModel.ids)

            change(page(NEWEST), replaces = true)
            end(load = 1)
            assertEquals(NEWEST.reversed().toList(), viewModel.ids)
            assertEquals(AnchorTarget.Newest, viewModel.anchor.target)
            assertFollows(viewModel)
        }

    @Test
    fun `after another part of the app loaded the newest messages`() =
        runViewModelTest {
            val viewModel = opened()

            change(page(NEWEST), replaces = true)

            assertEquals(NEWEST.reversed().toList(), viewModel.ids)
            assertFollows(viewModel)
        }

    @Test
    fun `after another part of the app loaded the newest messages while a jump waited that then failed`() =
        runViewModelTest {
            val viewModel = opened()
            send(viewModel, ChatEvent.OpenReply(FAR_BACK))

            change(page(NEWEST), replaces = true)
            end(load = 0, FAILED)

            assertEquals(NEWEST.reversed().toList(), viewModel.ids)
            assertFollows(viewModel)
        }

    @Test
    fun `after the messages on screen were loaded again`() =
        runViewModelTest {
            val viewModel = opened()
            leaveScreen(viewModel)
            change(page(KEPT))
            returnToScreen(viewModel)

            change(page(SHOWN), replaces = true)
            end(load = 0)

            assertEquals(SHOWN.reversed().toList(), viewModel.ids)
            assertFollows(viewModel)
        }

    @Test
    fun `after the messages on screen were loaded again while a jump waited that then failed`() =
        runViewModelTest {
            val viewModel = opened()
            val before = viewModel.anchor
            send(viewModel, ChatEvent.OpenReply(FAR_BACK))
            leaveScreen(viewModel)
            change(page(KEPT))
            returnToScreen(viewModel)
            assertEquals(2, loads.size)

            change(page(SHOWN), replaces = true)
            end(load = 1)
            end(load = 0, FAILED)

            assertEquals(SHOWN.reversed().toList(), viewModel.ids)
            assertEquals(before, viewModel.anchor)
            assertFollows(viewModel)
        }

    @Test
    fun `the messages of the last jump are followed while the next one waits, also if the history comes late`() =
        runViewModelTest {
            val histories = MutableStateFlow(page(SHOWN).copy(windowId = 1))
            val jumped = page(AROUND).copy(windowId = 2)
            val state = MutableStateFlow(WindowState(shown = ShownWindow(ListAnchor(1, AnchorTarget.Newest), jumped)))
            val shown = ShownMessages(PRIVATE_CHAT, messages, backgroundScope, state, { FAILED }, {})
            val followed = mutableListOf<ChatHistory>()
            backgroundScope.launch { shown.following(histories, flowOf(true)).collect { followed += it } }
            runCurrent()

            state.value = state.value.copy(replacing = setOf(Job()))
            histories.value = jumped
            runCurrent()
            assertTrue(followed.last() === jumped)

            histories.value = page(NEWEST).copy(windowId = 3)
            runCurrent()
            assertTrue(followed.last() === jumped)
        }

    private companion object {
        const val FAR_BACK = 50L
        val AROUND = 45L..55L
        val SHOWN = 100L..110L
        val ON_SCREEN = 100L..104L
        val NEWEST = 200L..210L

        /** What TDLib keeps of a closed chat: its last message. */
        val KEPT = 110L..110L
        val FAILED = Outcome.Failure(DomainError.Network)
    }
}
