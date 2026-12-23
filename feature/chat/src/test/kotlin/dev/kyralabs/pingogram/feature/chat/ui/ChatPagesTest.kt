package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.window
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * When [ChatWindow] asks for the next page, with pages that are answered at once: once the list has reported its
 * place with the page before in it ([ChatEvent.NearOldestChanged.loadId]), and as far ahead of the list as pages have
 * always loaded. Older pages first, then newer ones, which follow the same rules ([ChatPagesOnScreenTest] has the
 * list).
 */
class ChatPagesTest : ChatViewModelHarness() {
    private var loadId = 1L

    /** The chat as load 1 left it, with pages at either end that bring nothing new. */
    private fun TestScope.answeredAtOnce(): ChatViewModel {
        messages.onLoadOlder = { page() }
        messages.onLoadNewer = { page() }
        return showing(chat(), window(100L..149L).copy(loadId = loadId))
    }

    private fun page(): Outcome<Unit> {
        loadId++
        val loaded = messages.histories.value.getValue(PRIVATE_CHAT)
        messages.setHistory(PRIVATE_CHAT, loaded.copy(loadId = loadId))
        return Outcome.Success(Unit)
    }

    private val olderPages get() = messages.loadRequests.size

    private val newerPages get() = messages.loads.count { it == "newer" }

    @Test
    fun `the next older page waits until the list has laid out the one before`() =
        runTest {
            val viewModel = answeredAtOnce()

            send(viewModel, ChatEvent.NearOldestChanged(true, loadId = 1))
            assertEquals(1, olderPages)

            // The list, still as it was before the page.
            send(viewModel, ChatEvent.NearOldestChanged(true, loadId = 1))
            assertEquals(1, olderPages)

            send(viewModel, ChatEvent.NearOldestChanged(true, loadId = 2))
            assertEquals(2, olderPages)
        }

    @Test
    fun `the next newer page waits until the list has laid out the one before`() =
        runTest {
            val viewModel = answeredAtOnce()

            send(viewModel, ChatEvent.NearNewestChanged(true, loadId = 1))
            send(viewModel, ChatEvent.NearNewestChanged(true, loadId = 1))
            assertEquals(1, newerPages)

            send(viewModel, ChatEvent.NearNewestChanged(true, loadId = 2))
            assertEquals(2, newerPages)
        }

    @Test
    fun `one page loads ahead of a list that the page before took away from the end`() =
        runTest {
            val viewModel = answeredAtOnce()

            send(viewModel, ChatEvent.NearOldestChanged(true, loadId = 1))
            send(viewModel, ChatEvent.NearOldestChanged(false, loadId = 2))
            assertEquals(2, olderPages)

            send(viewModel, ChatEvent.NearOldestChanged(false, loadId = 3))
            assertEquals(2, olderPages)
        }

    @Test
    fun `the layout of another page does not try a failed one again`() =
        runTest {
            val viewModel = answeredAtOnce()
            messages.onLoadOlder = { Outcome.Failure(DomainError.Network) }

            send(viewModel, ChatEvent.NearOldestChanged(true, loadId = 1))
            send(viewModel, ChatEvent.NearNewestChanged(true, loadId = 1))
            send(viewModel, ChatEvent.NearOldestChanged(true, loadId = 2))
            assertEquals(1, olderPages)

            send(viewModel, ChatEvent.NearOldestChanged(false, loadId = 2))
            send(viewModel, ChatEvent.NearOldestChanged(true, loadId = 2))
            assertEquals(2, olderPages)
        }
}
