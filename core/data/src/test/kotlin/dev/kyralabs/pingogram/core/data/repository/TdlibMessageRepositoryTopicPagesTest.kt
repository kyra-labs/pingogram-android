package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewMessage
import dev.kyralabs.pingogram.core.testing.inTopic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * How many requests a forum topic's messages take, each of which goes to the server and back ([SERVER] ms), and in
 * which order (`docs/PERFORMANCE.md` §3): no page waits for the topic before it is asked for, and a topic the app
 * knows is not asked for at all. A tapped topic's opening page loads ahead of its conversation, no other one's.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryTopicPagesTest {
    private val client = FakeTdlibClient()

    /** The topic's messages on the server have ids 1 to this. */
    private var newestId = 0L

    private fun TestScope.topics(): TdlibForumTopicRepository {
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        return TdlibForumTopicRepository(client, backgroundScope, ForumReads(client, chats, backgroundScope))
    }

    private fun TestScope.repository(topics: TdlibForumTopicRepository? = null) =
        TdlibMessageRepository(
            client,
            backgroundScope,
            SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
            forumTopics = topics,
        )

    private fun inTopic(
        id: Long,
        topicId: Int = TOPIC,
    ) = message(id = id, chatId = FORUM).inTopic(TdApi.MessageTopicForum(topicId))

    private fun topic(
        lastMessage: TdApi.Message,
        unread: Int = 0,
        lastRead: Long = 0,
    ) = TdApi.ForumTopic().apply {
        info =
            TdApi.ForumTopicInfo().also {
                it.chatId = FORUM
                it.forumTopicId = TOPIC
                it.name = "Topic"
                it.icon = TdApi.ForumTopicIcon(0, 0)
                it.creatorId = TdApi.MessageSenderUser(1)
                // Else the hidden one every forum has is asked for.
                it.isGeneral = true
            }
        this.lastMessage = lastMessage
        unreadCount = unread
        lastReadInboxMessageId = lastRead
        notificationSettings = TdApi.ChatNotificationSettings()
    }

    /** The server holds messages 1 to [newest] of the topic, and takes [SERVER] ms for each answer. */
    private fun serve(newest: Long) {
        newestId = newest
        client.on(TdApi.GetForumTopicHistory::class) { request ->
            delay(SERVER)
            val from = if (request.fromMessageId == 0L) Long.MAX_VALUE else request.fromMessageId - request.offset
            val page = (1..newestId).filter { it <= from }.sortedDescending().take(request.limit)
            TdResult.Success(messages(*page.map { inTopic(it, request.forumTopicId) }.toTypedArray()))
        }
        client.on(TdApi.GetForumTopic::class) {
            delay(SERVER)
            TdResult.Success(topic(inTopic(newestId)))
        }
    }

    /** The topics with the topic in them, as its forum's list loaded it. */
    private suspend fun TestScope.knowing(topic: TdApi.ForumTopic): TdlibForumTopicRepository {
        client.on(TdApi.GetForumTopics::class, TdResult.Success(TdApi.ForumTopics(1, arrayOf(topic), 0, 0, 0)))
        val topics = topics()
        backgroundScope.launch { topics.recentTopics(FORUM, flowOf(0)).collect {} }
        topics.loadMore(FORUM)
        runCurrent()
        return topics
    }

    private suspend fun TdlibMessageRepository.snapshot(): ChatHistory = history(FORUM, FORUM_TOPIC).first()

    private val topicRequests get() = client.sentOf<TdApi.GetForumTopic>()

    private val historyRequests get() = client.sentOf<TdApi.GetForumTopicHistory>()

    @Test
    fun `a known topic opens at its first unread message with one request`() =
        runTest {
            serve(newest = 200)
            val repository = repository(knowing(topic(inTopic(200), unread = 100, lastRead = 100)))

            assertEquals(Outcome.Success(Unit), repository.loadAround(FORUM, 100, FORUM_TOPIC))

            assertEquals(1, historyRequests.size)
            assertEquals(0, topicRequests.size)
            assertEquals(SERVER, currentTime)
            assertFalse(repository.snapshot().reachedEnd)
        }

    @Test
    fun `a known topic's last message on a page with room after it is its end`() =
        runTest {
            serve(newest = 110)
            val repository = repository(knowing(topic(inTopic(110))))

            repository.loadAround(FORUM, 100, FORUM_TOPIC)

            assertTrue(repository.snapshot().reachedEnd)
            assertEquals(0, topicRequests.size)
        }

    @Test
    fun `each newer page of a known topic takes one request, to its end`() =
        runTest {
            serve(newest = 170)
            val repository = repository(knowing(topic(inTopic(170))))
            repository.loadAround(FORUM, 100, FORUM_TOPIC)

            repository.loadNewer(FORUM, FORUM_TOPIC)

            assertEquals(
                170L,
                repository
                    .snapshot()
                    .messages
                    .first()
                    .id,
            )
            assertTrue(repository.snapshot().reachedEnd)
            assertEquals(2, historyRequests.size)
            assertEquals(0, topicRequests.size)
        }

    @Test
    fun `newer messages than the known last one ask the topic, whose end may be further`() =
        runTest {
            serve(newest = 200)
            val repository = repository(knowing(topic(inTopic(110))))

            repository.loadAround(FORUM, 100, FORUM_TOPIC)

            assertFalse(repository.snapshot().reachedEnd)
        }

    @Test
    fun `the known last message at the edge of a full page asks the topic, whose end may be further`() =
        runTest {
            serve(newest = 200)
            val repository = repository(knowing(topic(inTopic(130))))

            repository.loadAround(FORUM, 100, FORUM_TOPIC)

            assertEquals(
                130L,
                repository
                    .snapshot()
                    .messages
                    .first()
                    .id,
            )
            assertFalse(repository.snapshot().reachedEnd)
        }

    @Test
    fun `a message that comes while the last page loads leaves it the end`() =
        runTest {
            serve(newest = 110)
            val repository = repository(knowing(topic(inTopic(110))))

            val opening = async { repository.loadAround(FORUM, 100, FORUM_TOPIC) }
            runCurrent()
            newestId = 111
            client.emit(updateNewMessage(inTopic(111)))
            opening.await()

            val history = repository.snapshot()
            assertTrue(history.reachedEnd)
            assertEquals(111L, history.messages.first().id)
        }

    @Test
    fun `a topic the app does not know loads its page and its end at the same time`() =
        runTest {
            serve(newest = 110)
            val repository = repository(topics())

            repository.loadAround(FORUM, 100, FORUM_TOPIC)

            assertTrue(repository.snapshot().reachedEnd)
            assertEquals(SERVER, currentTime)
        }

    @Test
    fun `a thread loads its page and its end at the same time`() =
        runTest {
            client.on(TdApi.GetMessageThreadHistory::class) {
                delay(SERVER)
                val reply = message(id = 101, chatId = FORUM).inTopic(TdApi.MessageTopicThread(THREAD))
                TdResult.Success(messages(reply))
            }
            client.on(TdApi.GetMessageThread::class) {
                delay(SERVER)
                TdResult.Success(
                    TdApi.MessageThreadInfo().also { thread ->
                        thread.replyInfo = TdApi.MessageReplyInfo().also { it.lastMessageId = 101 }
                    },
                )
            }
            val repository = repository()

            repository.loadAround(FORUM, 101, MessageTopic.Thread(THREAD))

            assertTrue(repository.history(FORUM, MessageTopic.Thread(THREAD)).first().reachedEnd)
            assertEquals(SERVER, currentTime)
        }

    @Test
    fun `a page that fails fails at once, without waiting for the end`() =
        runTest {
            serve(newest = 110)
            client.on(TdApi.GetForumTopicHistory::class, TdResult.Failure(TdError(400, "CHANNEL_PRIVATE")))
            val repository = repository(topics())

            assertTrue(repository.loadAround(FORUM, 100, FORUM_TOPIC) is Outcome.Failure)

            assertEquals(0L, currentTime)
        }

    @Test
    fun `a tapped topic's opening page loads ahead, and its conversation joins it`() =
        runTest {
            serve(newest = 200)
            val repository = repository(knowing(topic(inTopic(200), unread = 100, lastRead = 100)))

            val tap = async { repository.prefetchOpening(FORUM, FORUM_TOPIC) }
            runCurrent()
            val opening = async { repository.loadAround(FORUM, 100, FORUM_TOPIC) }
            runCurrent()
            tap.cancel()

            assertEquals(Outcome.Success(Unit), opening.await())
            assertEquals(1, historyRequests.size)
        }

    @Test
    fun `a tapped topic without unread messages loads its newest ones ahead`() =
        runTest {
            serve(newest = 200)
            val repository = repository(knowing(topic(inTopic(200), lastRead = 200)))

            repository.prefetchOpening(FORUM, FORUM_TOPIC)
            repository.loadNewest(FORUM, FORUM_TOPIC)

            assertEquals(listOf(0L), historyRequests.map { it.fromMessageId })
        }

    @Test
    fun `a topic whose forum's topics are not loaded loads nothing ahead`() =
        runTest {
            serve(newest = 200)
            val repository = repository(topics())

            repository.prefetchOpening(FORUM, FORUM_TOPIC)

            assertEquals(0, historyRequests.size)
            assertEquals(0, topicRequests.size)
        }

    private companion object {
        const val FORUM = -100L
        const val TOPIC = 7
        const val THREAD = 20L
        val FORUM_TOPIC = MessageTopic.Forum(TOPIC)

        /** One request to the server and back, in ms. */
        const val SERVER = 1_000L
    }
}
