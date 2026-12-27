package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Loads of [TdlibMessageRepository] whose caller left, as a jump does that another one replaces: one still waiting for
 * its turn never runs, unless somebody else waits for it too; one TDLib was asked for ends in the window, unless it
 * would replace the messages of an open conversation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryJumpTest {
    private val client = FakeTdlibClient()

    /** Until it is completed, TDLib answers no history, but for the newest messages unless [holdsNewest]. */
    private var held = CompletableDeferred<Unit>()
    private var holdsNewest = false

    /** The repository of a chat whose messages 1 to 1,000 are on the device, the newest page loaded if [isLoaded]. */
    private suspend fun TestScope.opened(isLoaded: Boolean = true): TdlibMessageRepository {
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = CHAT, lastMessage = message(id = NEWEST, chatId = CHAT)))
        }
        client.on(TdApi.GetChatHistory::class) { request ->
            if (request.fromMessageId != 0L || holdsNewest) held.await()
            val from = if (request.fromMessageId == 0L) NEWEST else request.fromMessageId - request.offset
            val page = (from downTo 1L).take(request.limit).map { message(id = it, chatId = CHAT) }
            TdResult.Success(messages(*page.toTypedArray()))
        }
        val repository =
            TdlibMessageRepository(
                client,
                backgroundScope,
                SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
            )
        if (isLoaded) repository.loadNewest(CHAT)
        return repository
    }

    /** The messages TDLib was asked for the messages around, in order. */
    private fun asked() =
        client
            .sentOf<TdApi.GetChatHistory>()
            .map { it.fromMessageId }
            .filter { it != 0L }

    /** Opens the conversation, which then observes the history; every history it gets, in order. */
    private fun TestScope.openConversation(repository: TdlibMessageRepository): List<ChatHistory> {
        val histories = mutableListOf<ChatHistory>()
        backgroundScope.launch { repository.history(CHAT).collect { histories += it } }
        runCurrent()
        return histories
    }

    /** Starts [load] and leaves it while TDLib has not answered. */
    private fun TestScope.leave(load: suspend () -> Unit) {
        val left = launch { load() }
        runCurrent()
        left.cancel()
        runCurrent()
    }

    private fun TestScope.answer() {
        held.complete(Unit)
        runCurrent()
    }

    private suspend fun TdlibMessageRepository.shown() = history(CHAT).first().messages.map { it.id }

    /** Jumps to each of [ids] in turn, each jump replacing the one before it. */
    private fun TestScope.jumpThrough(
        repository: TdlibMessageRepository,
        vararg ids: Long,
    ) {
        var jump: Job? = null
        ids.forEach { id ->
            jump?.cancel()
            jump = launch { repository.loadAround(CHAT, id) }
            runCurrent()
        }
    }

    @Test
    fun `five jumps, each replacing the one before, ask for the first and the last`() =
        runTest {
            val repository = opened()

            jumpThrough(repository, 800, 700, 600, 500, 400)
            held.complete(Unit)
            runCurrent()

            assertEquals(listOf(800L, 400L), asked())
            assertTrue(400L in repository.shown())
        }

    @Test
    fun `a waiting load that somebody else waits for too runs without the jump`() =
        runTest {
            val repository = opened()

            launch { repository.loadAround(CHAT, 800) }
            runCurrent()
            val jump = launch { repository.loadAround(CHAT, 700) }
            runCurrent()
            val other = async { repository.loadAround(CHAT, 700) }
            runCurrent()
            jump.cancel()
            held.complete(Unit)

            assertEquals(Outcome.Success(Unit), other.await())
            assertEquals(listOf(800L, 700L), asked())
        }

    @Test
    fun `a jump back to a message whose load was dropped loads it`() =
        runTest {
            val repository = opened()

            jumpThrough(repository, 800, 700, 600, 700)
            held.complete(Unit)
            runCurrent()

            assertEquals(listOf(800L, 700L), asked())
            assertTrue(700L in repository.shown())
        }

    @Test
    fun `when the conversation leaves, the load running ends in the window and the one waiting never runs`() =
        runTest {
            val repository = opened()

            val conversation =
                launch {
                    launch { repository.loadAround(CHAT, 800) }
                    launch { repository.loadOlder(CHAT) }
                }
            runCurrent()
            conversation.cancel()
            held.complete(Unit)
            runCurrent()

            assertEquals(listOf(800L), asked())
            assertTrue(800L in repository.shown())
        }

    // One that would replace messages, left while it runs

    @Test
    fun `it leaves an open conversation its messages`() =
        runTest {
            val repository = opened()
            val histories = openConversation(repository)
            val before = histories.last()

            leave { repository.loadAround(CHAT, 800) }
            answer()

            assertEquals(listOf(800L), asked())
            assertEquals(before.messages, histories.last().messages)
            assertEquals(before.windowId, histories.last().windowId)
        }

    @Test
    fun `so does the newest page`() =
        runTest {
            val repository = opened()
            answer()
            repository.loadAround(CHAT, 500)
            val histories = openConversation(repository)
            val before = histories.last()
            held = CompletableDeferred()
            holdsNewest = true

            leave { repository.loadNewest(CHAT) }
            answer()

            assertEquals(0L, client.sentOf<TdApi.GetChatHistory>().last().fromMessageId)
            assertEquals(before.messages, histories.last().messages)
            assertEquals(before.windowId, histories.last().windowId)
        }

    @Test
    fun `asked for again before the answer, it shows without another request`() =
        runTest {
            val repository = opened()
            val histories = openConversation(repository)

            leave { repository.loadAround(CHAT, 800) }
            val again = async { repository.loadAround(CHAT, 800) }
            runCurrent()
            answer()

            assertEquals(Outcome.Success(Unit), again.await())
            assertEquals(listOf(800L), asked())
            assertTrue(800L in histories.last().messages.map { it.id })
        }

    @Test
    fun `asked for again just as it is dropped, it loads anew`() =
        runTest {
            val repository = opened()
            var again: Deferred<Outcome<Unit>>? = null
            // Runs within the very change of the history that ends the load.
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                repository.history(CHAT).drop(1).collect {
                    if (again == null) {
                        again = async(start = CoroutineStart.UNDISPATCHED) { repository.loadAround(CHAT, 800) }
                    }
                }
            }

            leave { repository.loadAround(CHAT, 800) }
            answer()

            assertEquals(Outcome.Success(Unit), again?.await())
            assertTrue(800L in repository.shown())
        }

    @Test
    fun `it ends in the window once the conversation is closed, which opens there again`() =
        runTest {
            val repository = opened()
            val conversation = launch { repository.history(CHAT).collect {} }
            runCurrent()

            leave { repository.loadAround(CHAT, 800) }
            conversation.cancel()
            answer()

            assertTrue(800L in repository.shown())
        }

    @Test
    fun `whether the conversation is open counts as the answer comes`() =
        runTest {
            val repository = opened()

            leave { repository.loadAround(CHAT, 800) }
            val histories = openConversation(repository)
            answer()

            assertEquals(
                NEWEST,
                histories
                    .last()
                    .messages
                    .first()
                    .id,
            )
        }

    @Test
    fun `it fills an open conversation that has no messages`() =
        runTest {
            val repository = opened(isLoaded = false)
            val histories = openConversation(repository)

            leave { repository.loadAround(CHAT, 800) }
            answer()

            assertTrue(800L in histories.last().messages.map { it.id })
        }

    @Test
    fun `an older page comes in all the same`() =
        runTest {
            val repository = opened()
            val histories = openConversation(repository)
            val before = histories.last().messages

            leave { repository.loadOlder(CHAT) }
            answer()

            val after = histories.last().messages
            assertEquals(before, after.take(before.size))
            assertTrue(after.size > before.size)
        }

    private companion object {
        const val CHAT = 100L
        const val NEWEST = 1_000L
    }
}
