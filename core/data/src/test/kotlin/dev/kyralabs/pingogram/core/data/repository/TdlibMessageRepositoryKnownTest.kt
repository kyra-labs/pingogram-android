package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What [TdlibMessageRepository] knows without waiting: the history a conversation shows. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryKnownTest {
    private val client = FakeTdlibClient()

    private fun TestScope.repository() =
        TdlibMessageRepository(
            client,
            backgroundScope,
            SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
        )

    /** A repository with the first page of [CHAT] loaded, a chat whose messages have [ids]. */
    private suspend fun TestScope.repositoryWith(vararg ids: Long) =
        repository().also { repository ->
            val page = ids.sortedArrayDescending().map { message(id = it, chatId = CHAT) }.toTypedArray()
            client.on(TdApi.GetChatHistory::class, TdResult.Success(messages(*page)))
            repository.loadOlder(CHAT)
        }

    @Test
    fun `the history of a chat being collected that holds the message is known at once`() =
        runTest {
            val repository = repositoryWith(1, 2, 3)
            val shown = backgroundScope.launch { repository.history(CHAT).collect {} }
            runCurrent()

            assertEquals(listOf(3L, 2L, 1L), repository.knownHistory(CHAT, 2)?.messages?.map { it.id })
            assertEquals(repository.history(CHAT).first(), repository.knownHistory(CHAT, 3))
            shown.cancel()
        }

    @Test
    fun `no history is known where nothing collects it`() =
        runTest {
            val repository = repositoryWith(1, 2, 3)
            assertEquals(null, repository.knownHistory(CHAT, 2))

            val shown = backgroundScope.launch { repository.history(CHAT).collect {} }
            runCurrent()
            shown.cancel()
            runCurrent()

            assertEquals(null, repository.knownHistory(CHAT, 2))
        }

    @Test
    fun `no history is known for a message that is not loaded, or of another chat`() =
        runTest {
            val repository = repositoryWith(1, 2, 3)
            val shown = backgroundScope.launch { repository.history(CHAT).collect {} }
            runCurrent()

            assertEquals(null, repository.knownHistory(CHAT, 9))
            assertEquals(null, repository.knownHistory(OTHER_CHAT, 2))
            shown.cancel()
        }

    private companion object {
        const val CHAT = 100L
        const val OTHER_CHAT = 200L
    }
}
