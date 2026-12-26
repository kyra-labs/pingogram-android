package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import dev.kyralabs.pingogram.core.testing.inTopic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The newest messages on the device in a history whose load waits for the server
 * ([TdlibMessageRepository.previewNewest]): its page replaces them, unless the user reads them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryPreviewTest {
    private val client = FakeTdlibClient()

    /** What the server says to the page asked of it: an error, or null for the messages. */
    private val answer = CompletableDeferred<TdError?>()

    private fun forumMessage(id: Long) =
        message(id = id, chatId = CHAT).inTopic(TdApi.MessageTopicForum(if (id % 2 == 0L) TOPIC else TOPIC + 1))

    /** The chat's messages 1 to [NEWEST], of which the device has the last ten; topic [TOPIC] has the even ones. */
    private fun serve() {
        client.on(TdApi.GetChat::class) {
            TdResult.Success(chat(id = CHAT).also { it.lastMessage = forumMessage(NEWEST) })
        }
        client.on(TdApi.GetChatHistory::class) { request ->
            if (request.onlyLocal) {
                val from = request.fromMessageId
                val ids = (NEWEST downTo NEWEST - 9).filter { from == 0L || it < from }
                TdResult.Success(messages(*ids.map(::forumMessage).toTypedArray()))
            } else {
                around(request.fromMessageId) { true }
            }
        }
        client.on(TdApi.GetForumTopicHistory::class) { request -> around(request.fromMessageId) { it % 2 == 0L } }
        client.on(TdApi.GetForumTopic::class, TdResult.Failure(TdError(500, "No connection")))
        client.on(TdApi.GetMessageThreadHistory::class) { request -> around(request.fromMessageId) { true } }
        client.on(TdApi.GetMessageThread::class, TdResult.Failure(TdError(500, "No connection")))
    }

    private suspend fun around(
        id: Long,
        holds: (Long) -> Boolean,
    ): TdResult<TdApi.Messages> {
        val error = answer.await()
        val ids = (id + 5 downTo id - 5).filter(holds)
        return if (error == null) {
            TdResult.Success(messages(*ids.map(::forumMessage).toTypedArray()))
        } else {
            TdResult.Failure(error)
        }
    }

    private fun TestScope.repository() =
        TdlibMessageRepository(
            client,
            backgroundScope,
            SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
        )

    private suspend fun TdlibMessageRepository.snapshot(topic: MessageTopic? = null): ChatHistory =
        history(CHAT, topic).first()

    private val ChatHistory.ids get() = messages.map { it.id }

    @Test
    fun `the newest messages show while the server is asked, and its page replaces them`() =
        runTest {
            serve()
            val repository = repository()
            val load = async { repository.loadAround(CHAT, PLACE) }
            runCurrent()

            assertTrue(repository.previewNewest(CHAT))
            val preview = repository.snapshot()
            assertEquals((NEWEST downTo NEWEST - 9).toList(), preview.ids)
            assertTrue(preview.reachedEnd)
            assertFalse(preview.reachedStart)

            answer.complete(null)
            assertEquals(Outcome.Success(Unit), load.await())
            val history = repository.snapshot()
            assertEquals((PLACE + 5 downTo PLACE - 5).toList(), history.ids)
            assertFalse(history.reachedEnd)
            assertTrue(history.windowId > preview.windowId && history.loadId > preview.loadId)
        }

    @Test
    fun `kept, the page that comes changes nothing but the load, and older pages go on from there`() =
        runTest {
            serve()
            val repository = repository()
            val load = async { repository.loadAround(CHAT, PLACE) }
            runCurrent()
            repository.previewNewest(CHAT)
            val preview = repository.snapshot()

            assertTrue(repository.keepPreview(CHAT))
            answer.complete(null)
            load.await()

            val history = repository.snapshot()
            assertEquals(preview.ids, history.ids)
            assertEquals(preview.windowId, history.windowId)
            assertTrue(history.reachedEnd && history.loadId > preview.loadId)

            repository.loadOlder(CHAT)
            assertEquals((NEWEST downTo NEWEST - 14).toList(), repository.snapshot().ids)

            // Only that page: the next one asked for takes their place.
            repository.loadAround(CHAT, PLACE)
            assertEquals((PLACE + 5 downTo PLACE - 5).toList(), repository.snapshot().ids)
        }

    @Test
    fun `what happens in the chat meanwhile shows at once`() =
        runTest {
            serve()
            val repository = repository()
            val load = async { repository.loadAround(CHAT, PLACE) }
            runCurrent()
            repository.previewNewest(CHAT)

            client.emit(TdApi.UpdateNewMessage(forumMessage(NEWEST + 1)))
            client.emit(TdApi.UpdateDeleteMessages(CHAT, longArrayOf(NEWEST - 1), true, false))
            runCurrent()

            assertEquals(listOf(NEWEST + 1, NEWEST, NEWEST - 2), repository.snapshot().ids.take(3))
            answer.complete(null)
            load.await()
        }

    @Test
    fun `they stay after a failure, when there is nothing to keep them from`() =
        runTest {
            serve()
            val repository = repository()
            val load = async { repository.loadAround(CHAT, PLACE) }
            runCurrent()
            repository.previewNewest(CHAT)

            answer.complete(TdError(500, "No connection"))

            assertTrue(load.await() is Outcome.Failure)
            assertEquals(NEWEST, repository.snapshot().ids.first())
            assertFalse(repository.keepPreview(CHAT))
        }

    @Test
    fun `after the answer they do not come any more`() =
        runTest {
            serve()
            val repository = repository()
            answer.complete(null)
            repository.loadAround(CHAT, PLACE)

            assertFalse(repository.previewNewest(CHAT))
            assertFalse(repository.keepPreview(CHAT))
            assertEquals((PLACE + 5 downTo PLACE - 5).toList(), repository.snapshot().ids)
        }

    @Test
    fun `a topic shows its own among the forum's, however few`() =
        runTest {
            serve()
            val repository = repository()
            val load = async { repository.loadAround(CHAT, PLACE, FORUM_TOPIC) }
            runCurrent()

            assertTrue(repository.previewNewest(CHAT, FORUM_TOPIC))

            assertEquals(listOf(500L, 498L, 496L, 494L, 492L), repository.snapshot(FORUM_TOPIC).ids)
            answer.complete(null)
            load.await()
        }

    @Test
    fun `comments have none on the device`() =
        runTest {
            serve()
            val repository = repository()
            val thread = MessageTopic.Thread(threadId = PLACE)
            val load = async { repository.loadAround(CHAT, PLACE, thread) }
            runCurrent()

            assertFalse(repository.previewNewest(CHAT, thread))

            assertTrue(repository.snapshot(thread).messages.isEmpty())
            answer.complete(null)
            load.await()
        }

    private companion object {
        const val CHAT = -100L
        const val TOPIC = 7
        const val NEWEST = 500L
        const val PLACE = 300L
        val FORUM_TOPIC = MessageTopic.Forum(TOPIC)
    }
}
