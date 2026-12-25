package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [TdlibMessageRepository] when the server does not answer a load: whoever asks again after about ten seconds (Try
 * again, the conversation opened anew, a jump) sends a new request instead of waiting for the one that hangs, whose
 * late answer changes nothing any more. One that has only just started is still shared.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryLateLoadTest {
    private val client = FakeTdlibClient()

    /** The answers of the server to the history requests, in order; the ones not completed hang. */
    private val answers = List(5) { CompletableDeferred<TdResult<TdApi.Messages>>() }
    private var asked = 0

    private fun TestScope.repository(): TdlibMessageRepository {
        client.on(TdApi.GetChat::class) { TdResult.Success(chat(id = it.chatId, lastMessage = message(NEWEST))) }
        client.on(TdApi.GetChatHistory::class) {
            if (it.onlyLocal) TdResult.Success(messages()) else answers[asked++].await()
        }
        client.on(TdApi.GetForumTopic::class) { TdResult.Success(TdApi.ForumTopic()) }
        client.on(TdApi.GetForumTopicHistory::class) { answers[asked++].await() }
        return TdlibMessageRepository(
            client = client,
            scope = backgroundScope,
            linkPreviews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
        ).also { runCurrent() }
    }

    private fun answer(
        request: Int,
        vararg ids: Long,
        topic: TdApi.MessageTopic? = null,
    ) {
        val page = ids.map { id -> message(id = id, chatId = CHAT).apply { topicId = topic } }
        answers[request].complete(TdResult.Success(messages(*page.toTypedArray())))
    }

    private suspend fun TdlibMessageRepository.ids(topic: MessageTopic? = null) =
        history(CHAT, topic).first().messages.map { it.id }

    private fun TestScope.after(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    @Test
    fun `the same load asked for again sends a new request, which answers both`() =
        runTest {
            val repository = repository()
            val stuck = async { repository.loadNewest(CHAT) }
            after(10.seconds)

            val again = async { repository.loadNewest(CHAT) }
            runCurrent()
            assertEquals(2, asked)
            answer(request = 1, 20, 19)
            runCurrent()

            assertTrue(again.isCompleted && stuck.isCompleted)
            assertEquals(Outcome.Success(Unit), again.await())
            assertEquals(Outcome.Success(Unit), stuck.await())
            assertEquals(listOf(20L, 19L), repository.ids())
        }

    @Test
    fun `the late answer of the load that hung changes nothing`() =
        runTest {
            val repository = repository()
            async { repository.loadNewest(CHAT) }
            after(10.seconds)
            val again = async { repository.loadNewest(CHAT) }
            runCurrent()

            answer(request = 0, 3, 2, 1)
            runCurrent()
            assertEquals(emptyList<Long>(), repository.ids())
            answer(request = 1, 20, 19)
            again.await()

            assertEquals(listOf(20L, 19L), repository.ids())
        }

    @Test
    fun `another kind of load does not wait behind it`() =
        runTest {
            val repository = repository()
            val stuck = async { repository.loadNewest(CHAT) }
            after(10.seconds)

            val around = async { repository.loadAround(CHAT, messageId = 5) }
            runCurrent()
            answer(request = 1, 6, 5, 4)
            runCurrent()

            assertTrue(around.isCompleted)
            // As if the first load had ended before the second one: what was asked for last stays.
            assertEquals(Outcome.Success(Unit), stuck.await())
            assertEquals(listOf(6L, 5L, 4L), repository.ids())
            assertEquals(2, asked)
        }

    @Test
    fun `the one who asked for the new load leaving, it still ends the wait of the others`() =
        runTest {
            val repository = repository()
            val stuck = async { repository.loadNewest(CHAT) }
            after(10.seconds)
            val again = async { repository.prefetchOpening(CHAT) }
            runCurrent()

            again.cancel()
            runCurrent()
            answer(request = 1, 20, 19)

            assertEquals(Outcome.Success(Unit), stuck.await())
            assertEquals(listOf(20L, 19L), repository.ids())
        }

    @Test
    fun `a topic's load asked for again sends a new request`() =
        runTest {
            val topic = MessageTopic.Forum(TOPIC)
            val repository = repository()
            async { repository.loadNewest(CHAT, topic) }
            after(10.seconds)

            val again = async { repository.loadNewest(CHAT, topic) }
            runCurrent()
            answer(request = 1, 20, 19, topic = TdApi.MessageTopicForum(TOPIC))

            assertEquals(Outcome.Success(Unit), again.await())
            assertEquals(listOf(20L, 19L), repository.ids(topic))
        }

    @Test
    fun `the new request hanging too, the next one asked for passes it as well`() =
        runTest {
            val repository = repository()
            repeat(2) {
                async { repository.loadNewest(CHAT) }
                after(10.seconds)
            }

            val third = async { repository.loadNewest(CHAT) }
            runCurrent()
            answer(request = 2, 20, 19)

            assertEquals(Outcome.Success(Unit), third.await())
        }

    @Test
    fun `a load that has only just started is shared`() =
        runTest {
            val repository = repository()
            val first = async { repository.loadNewest(CHAT) }
            after(5.seconds)

            val second = async { repository.loadNewest(CHAT) }
            runCurrent()
            assertEquals(1, asked)
            answer(request = 0, 20, 19)

            assertEquals(Outcome.Success(Unit), first.await())
            assertEquals(Outcome.Success(Unit), second.await())
        }

    @Test
    fun `nobody asking again, a slow answer still counts`() =
        runTest {
            val repository = repository()
            val slow = async { repository.loadNewest(CHAT) }
            after(20.seconds)

            answer(request = 0, 20, 19)

            assertEquals(Outcome.Success(Unit), slow.await())
            assertEquals(listOf(20L, 19L), repository.ids())
            assertEquals(1, asked)
        }

    @Test
    fun `leaving the one who waits for the load that hung cancels only that caller`() =
        runTest {
            val repository = repository()
            val left = async { repository.loadNewest(CHAT) }
            after(10.seconds)
            left.cancel()

            val again = async { repository.loadNewest(CHAT) }
            runCurrent()
            answer(request = 1, 20, 19)

            assertEquals(Outcome.Success(Unit), again.await())
            assertTrue(left.isCancelled)
        }

    private companion object {
        const val CHAT = 1L
        const val NEWEST = 20L
        const val TOPIC = 5
    }
}
