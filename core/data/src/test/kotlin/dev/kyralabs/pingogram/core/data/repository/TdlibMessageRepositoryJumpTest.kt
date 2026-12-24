package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Loads of [TdlibMessageRepository] whose caller left, as a jump does that another one replaces: one still waiting for
 * its turn never runs, unless somebody else waits for it too; one TDLib was asked for ends in the window.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryJumpTest {
    private val client = FakeTdlibClient()

    /** Until it is completed, TDLib answers no history. */
    private val held = CompletableDeferred<Unit>()

    /** The repository of a chat whose messages 1 to 1,000 are on the device, the newest page loaded. */
    private suspend fun TestScope.opened(): TdlibMessageRepository {
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = CHAT, lastMessage = message(id = NEWEST, chatId = CHAT)))
        }
        client.on(TdApi.GetChatHistory::class) { request ->
            if (request.fromMessageId != 0L) held.await()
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
        repository.loadNewest(CHAT)
        return repository
    }

    /** The messages TDLib was asked for the messages around, in order. */
    private fun asked() =
        client
            .sentOf<TdApi.GetChatHistory>()
            .map { it.fromMessageId }
            .filter { it != 0L }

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

    private companion object {
        const val CHAT = 100L
        const val NEWEST = 1_000L
    }
}
