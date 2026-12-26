package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [TdlibMessageRepository] when the server does not answer a load: once nobody waits for it any more, whoever asks
 * after about ten seconds (Try again, the conversation opened anew) sends a new request instead of waiting for the one
 * that hangs, whose late answer changes nothing any more. While someone waits for it, it keeps its turn, so everyone
 * gets the messages they asked for; one that has only just started is shared.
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

    /** A load that hung for ten seconds, and that its caller gave up on. */
    private fun TestScope.leftHanging(load: suspend () -> Outcome<Unit>) {
        val left = async { load() }
        after(10.seconds)
        left.cancel()
        runCurrent()
        assertEquals(1, asked)
    }

    // Nobody waits for it

    @Test
    fun `the same load asked for again sends a new request`() =
        runTest {
            val repository = repository()
            leftHanging { repository.loadNewest(CHAT) }

            val again = async { repository.loadNewest(CHAT) }
            runCurrent()
            answer(request = 1, 20, 19)

            assertEquals(Outcome.Success(Unit), again.await())
            assertEquals(listOf(20L, 19L), repository.ids())
        }

    @Test
    fun `the late answer of the load that hung changes nothing`() =
        runTest {
            val repository = repository()
            leftHanging { repository.loadNewest(CHAT) }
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
    fun `another load does not wait behind it either`() =
        runTest {
            val repository = repository()
            leftHanging { repository.loadNewest(CHAT) }

            val around = async { repository.loadAround(CHAT, messageId = 5) }
            runCurrent()
            answer(request = 1, 6, 5, 4)

            assertEquals(Outcome.Success(Unit), around.await())
            assertEquals(listOf(6L, 5L, 4L), repository.ids())
        }

    @Test
    fun `a topic's load asked for again sends a new request`() =
        runTest {
            val topic = MessageTopic.Forum(TOPIC)
            val repository = repository()
            leftHanging { repository.loadNewest(CHAT, topic) }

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
                val left = async { repository.loadNewest(CHAT) }
                after(10.seconds)
                left.cancel()
            }

            val third = async { repository.loadNewest(CHAT) }
            runCurrent()
            answer(request = 2, 20, 19)

            assertEquals(Outcome.Success(Unit), third.await())
        }

    @Test
    fun `a prefetch that hangs holds up nobody, and ends as if its request had timed out`() =
        runTest {
            val repository = repository()
            val prefetch = async { repository.prefetchOpening(CHAT) }
            after(10.seconds)

            val opening = async { repository.loadNewest(CHAT) }
            runCurrent()
            answer(request = 1, 20, 19)

            assertEquals(Outcome.Success(Unit), opening.await())
            assertEquals(Outcome.Failure(DomainError.Network), prefetch.await())
            assertEquals(listOf(20L, 19L), repository.ids())
        }

    @Test
    fun `a load that waits behind it gets its turn once the last one waiting for it leaves`() =
        runTest {
            val repository = repository()
            val late = async { repository.loadAround(CHAT, messageId = 5) }
            val newest = async { repository.loadNewest(CHAT) }
            after(10.seconds)
            assertEquals(1, asked)

            late.cancel()
            runCurrent()
            assertEquals(2, asked)
            answer(request = 1, 20, 19)

            assertEquals(Outcome.Success(Unit), newest.await())
            assertEquals(listOf(20L, 19L), repository.ids())
        }

    @Test
    fun `left at once, it gives way to the load behind it as soon as it hangs`() =
        runTest {
            val repository = repository()
            val left = async { repository.loadAround(CHAT, messageId = 5) }
            after(3.seconds)
            left.cancel()
            val newest = async { repository.loadNewest(CHAT) }
            after(4.seconds)
            assertEquals(1, asked)

            after(1.seconds)
            assertEquals(2, asked)
            answer(request = 1, 20, 19)

            assertEquals(Outcome.Success(Unit), newest.await())
        }

    // Someone waits for it

    @Test
    fun `another load waits for its turn, and each brings its own messages`() =
        runTest {
            val repository = repository()
            val late = async { repository.loadAround(CHAT, messageId = 5) }
            after(10.seconds)

            val newest = async { repository.loadNewest(CHAT) }
            runCurrent()
            assertEquals(1, asked)
            answer(request = 0, 6, 5, 4)
            runCurrent()
            assertEquals(Outcome.Success(Unit), late.await())
            assertFalse(newest.isCompleted)
            assertEquals(listOf(6L, 5L, 4L), repository.ids())

            answer(request = 1, 20, 19)
            assertEquals(Outcome.Success(Unit), newest.await())
            assertEquals(listOf(20L, 19L), repository.ids())
        }

    @Test
    fun `the same load asked for by someone else, as the widget does, waits for the same answer`() =
        runTest {
            val repository = repository()
            val late = async { repository.loadNewest(CHAT) }
            after(10.seconds)

            val widget = async { repository.loadNewest(CHAT) }
            runCurrent()
            assertEquals(1, asked)
            answer(request = 0, 20, 19)

            assertEquals(Outcome.Success(Unit), late.await())
            assertEquals(Outcome.Success(Unit), widget.await())
        }

    @Test
    fun `a prefetch does not take its turn`() =
        runTest {
            val repository = repository()
            val late = async { repository.loadAround(CHAT, messageId = 5) }
            after(10.seconds)

            async { repository.prefetchOpening(CHAT) }
            runCurrent()
            assertEquals(1, asked)
            answer(request = 0, 6, 5, 4)
            runCurrent()

            assertEquals(Outcome.Success(Unit), late.await())
            answer(request = 1, 20, 19)
        }

    // Not late, or nobody asks again

    @Test
    fun `a load that has only just started is shared, also once its caller left`() =
        runTest {
            val repository = repository()
            val left = async { repository.loadNewest(CHAT) }
            after(5.seconds)
            left.cancel()
            runCurrent()

            val second = async { repository.loadNewest(CHAT) }
            runCurrent()
            assertEquals(1, asked)
            answer(request = 0, 20, 19)

            assertEquals(Outcome.Success(Unit), second.await())
        }

    @Test
    fun `nobody asking again, a slow answer still counts`() =
        runTest {
            val repository = repository()
            leftHanging { repository.loadNewest(CHAT) }
            after(10.seconds)

            answer(request = 0, 20, 19)
            runCurrent()

            assertEquals(listOf(20L, 19L), repository.ids())
            assertEquals(1, asked)
        }

    private companion object {
        const val CHAT = 1L
        const val NEWEST = 20L
        const val TOPIC = 5
    }
}
