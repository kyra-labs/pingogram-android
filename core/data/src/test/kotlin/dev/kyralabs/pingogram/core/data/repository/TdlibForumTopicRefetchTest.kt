package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.ForumTopicList
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateDeleteMessages
import dev.kyralabs.pingogram.core.testing.inTopic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes

/**
 * When a forum's topic is fetched again. TDLib reports every topic it gets, changed or not, just before its answer, so
 * a fetch for each report would go on without an end.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibForumTopicRefetchTest {
    private val client = FakeTdlibClient()

    private fun TestScope.repository(): TdlibForumTopicRepository {
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        return TdlibForumTopicRepository(client, backgroundScope, ForumReads(client, chats, backgroundScope))
    }

    private fun topic(
        id: Int,
        unread: Int = 0,
        readUpTo: Long = 0,
        isPinned: Boolean = false,
    ) = TdApi.ForumTopic(
        TdApi.ForumTopicInfo(
            FORUM,
            id,
            "Topic $id",
            TdApi.ForumTopicIcon(0x6FB9F0, 0),
            0,
            TdApi.MessageSenderUser(1),
            id == GENERAL,
            false,
            false,
            false,
            false,
        ),
        message(id = id * 10L, chatId = FORUM).inTopic(TdApi.MessageTopicForum(id)),
        0,
        isPinned,
        unread,
        readUpTo,
        0,
        0,
        0,
        0,
        TdApi.ChatNotificationSettings(),
        null,
    )

    /** A forum's only page. */
    private fun page(vararg topics: TdApi.ForumTopic) =
        TdResult.Success(TdApi.ForumTopics(topics.size, arrayOf(*topics), 0, 0, 0))

    /** TDLib's updates of [topics]: it sends both for every topic it gets, changed or not, before its answer. */
    private suspend fun report(vararg topics: TdApi.ForumTopic) =
        topics.forEach { topic ->
            client.emit(TdApi.UpdateForumTopicInfo(topic.info))
            client.emit(
                TdApi.UpdateForumTopic(
                    FORUM,
                    topic.info.forumTopicId,
                    topic.isPinned,
                    topic.lastReadInboxMessageId,
                    0,
                    0,
                    0,
                    0,
                    topic.notificationSettings,
                    null,
                ),
            )
        }

    /** TDLib takes away messages [ids]: only from its memory where [fromCache]. */
    private suspend fun takeAway(
        vararg ids: Long,
        fromCache: Boolean,
    ) = client.emit(updateDeleteMessages(FORUM, *ids, isPermanent = !fromCache, fromCache = fromCache))

    private fun messageInTwo(id: Long) = message(id = id, chatId = FORUM).inTopic(TdApi.MessageTopicForum(2))

    /** The topics fetched one by one. */
    private fun single() = client.sentOf<TdApi.GetForumTopic>().map { it.forumTopicId }

    /** TDLib gives [topic] when asked for it, and reports it first. */
    private fun givesAndReports(topic: TdApi.ForumTopic) =
        client.on(TdApi.GetForumTopic::class) {
            // An endless loop fails the test instead of hanging it.
            if (client.sentOf<TdApi.GetForumTopic>().size > 3) awaitCancellation()
            report(topic)
            TdResult.Success(topic)
        }

    /** Observes the forum's topics in the background, as a screen does, and returns the latest list each time. */
    private fun TestScope.observed(repository: TdlibForumTopicRepository): () -> ForumTopicList {
        var latest: ForumTopicList? = null
        backgroundScope.launch(
            UnconfinedTestDispatcher(testScheduler),
        ) { repository.topics(FORUM).collect { latest = it } }
        return { checkNotNull(latest) }
    }

    @Test
    fun `a topic fetched again is not fetched once more for TDLib's report of it`() =
        runTest {
            client.on(
                TdApi.GetForumTopics::class,
                page(topic(GENERAL), topic(2, unread = 4)),
            )
            givesAndReports(topic(2, unread = 1, readUpTo = 15))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)

            report(topic(2, readUpTo = 15))
            runCurrent()
            report(topic(2, readUpTo = 15))
            runCurrent()

            assertEquals(1, topics().topics.single { it.id == 2 }.unreadCount)
            assertEquals(1, client.sentOf<TdApi.GetForumTopic>().size)
        }

    @Test
    fun `a topic pinned elsewhere moves up with the report alone`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(3), topic(2, unread = 4)))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)

            report(topic(2, isPinned = true))
            runCurrent()

            assertEquals(listOf(GENERAL, 2, 3), topics().topics.map { it.id })
            assertEquals(4, topics().topics.single { it.id == 2 }.unreadCount)
            assertTrue(single().isEmpty())
        }

    @Test
    fun `topics TDLib drops from its memory are loaded again with one request`() =
        runTest {
            val topics = arrayOf(topic(GENERAL), topic(2, unread = 4, readUpTo = 12), topic(3), topic(4))
            client.on(TdApi.GetForumTopics::class) {
                report(*topics)
                page(*topics)
            }
            val repository = repository()
            val list = observed(repository)
            repository.loadMore(FORUM)
            topics[1] = topic(2, readUpTo = 20)

            takeAway(10, 20, 30, fromCache = true)
            runCurrent()

            assertEquals(2, client.sentOf<TdApi.GetForumTopics>().size)
            assertTrue(single().isEmpty())
            assertEquals(0, list().topics.single { it.id == 2 }.unreadCount)
        }

    @Test
    fun `a topic the pages leave out is fetched as the others are loaded again`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(2), topic(3)))
            client.on(TdApi.GetForumTopic::class, TdResult.Success(topic(GENERAL)))
            val repository = repository()
            observed(repository)
            repository.loadMore(FORUM)
            assertEquals(listOf(GENERAL), single())

            takeAway(10, 20, 30, fromCache = true)
            runCurrent()

            assertEquals(2, client.sentOf<TdApi.GetForumTopics>().size)
            assertEquals(listOf(GENERAL, GENERAL), single())
        }

    @Test
    fun `a deleted last message is replaced, however long TDLib takes`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2)))
            val left = topic(2).apply { lastMessage = messageInTwo(19) }
            client.on(TdApi.GetForumTopic::class) {
                answer.await()
                report(left)
                TdResult.Success(left)
            }
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)

            takeAway(20, fromCache = false)
            runCurrent()
            advanceTimeBy(REQUEST_TIMEOUT * 2)
            answer.complete(Unit)
            runCurrent()

            val newest = topics().topics.single { it.id == 2 }.lastMessage
            assertEquals(19L, newest?.id)
            assertEquals(listOf(2), single())
        }

    @Test
    fun `topics TDLib dropped are asked for again after a failure, and not once they came`() =
        runTest {
            val topics = arrayOf(topic(GENERAL), topic(2), topic(3))
            client.on(TdApi.GetForumTopics::class, page(*topics))
            val repository = repository()
            observed(repository)
            repository.loadMore(FORUM)

            client.on(TdApi.GetForumTopics::class, TdResult.Failure(TdError(500, "Internal")))
            takeAway(10, 20, 30, fromCache = true)
            runCurrent()
            assertEquals(2, client.sentOf<TdApi.GetForumTopics>().size)

            client.on(TdApi.GetForumTopics::class, page(*topics))
            advanceTimeBy(5.minutes)
            assertEquals(3, client.sentOf<TdApi.GetForumTopics>().size)
        }

    @Test
    fun `nobody asks for dropped topics before Telegram's wait is over`() =
        runTest {
            val topics = arrayOf(topic(GENERAL), topic(2), topic(3))
            client.on(TdApi.GetForumTopics::class, page(*topics))
            val repository = repository()
            observed(repository)
            repository.loadMore(FORUM)
            client.on(TdApi.GetForumTopics::class, TdResult.Failure(TdError(429, "Too Many Requests: retry after 600")))
            takeAway(10, 20, 30, fromCache = true)
            runCurrent()

            repeat(5) { observed(repository) }
            advanceTimeBy(9.minutes)
            assertEquals(2, client.sentOf<TdApi.GetForumTopics>().size)

            client.on(TdApi.GetForumTopics::class, page(*topics))
            advanceTimeBy(60.minutes)
            assertEquals(3, client.sentOf<TdApi.GetForumTopics>().size)
        }

    @Test
    fun `nobody asks for one dropped topic before Telegram's wait is over`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2)))
            client.on(TdApi.GetForumTopic::class, TdResult.Failure(TdError(429, "Too Many Requests: retry after 600")))
            val repository = repository()
            observed(repository)
            repository.loadMore(FORUM)
            takeAway(20, fromCache = true)
            runCurrent()

            repeat(5) { observed(repository) }
            advanceTimeBy(9.minutes)
            assertEquals(listOf(2), single())

            client.on(TdApi.GetForumTopic::class, TdResult.Success(topic(2)))
            advanceTimeBy(60.minutes)
            assertEquals(listOf(2, 2), single())
        }

    @Test
    fun `an open forum asks each minute until the dropped topics are back`() =
        runTest {
            val topics = arrayOf(topic(GENERAL), topic(2), topic(3))
            client.on(TdApi.GetForumTopics::class, page(*topics))
            val repository = repository()
            observed(repository)
            repository.loadMore(FORUM)
            client.on(TdApi.GetForumTopics::class, TdResult.Failure(TdError(500, "Internal")))
            takeAway(10, 20, 30, fromCache = true)

            advanceTimeBy(10.minutes)
            assertEquals(11, client.sentOf<TdApi.GetForumTopics>().size)

            client.on(TdApi.GetForumTopics::class, page(*topics))
            advanceTimeBy(60.minutes)
            assertEquals(12, client.sentOf<TdApi.GetForumTopics>().size)
        }

    @Test
    fun `topics dropped again while the next page is on its way are not fetched one by one`() =
        runTest {
            val topics = (1..120).map { topic(it) }
            val messages = LongArray(120) { (it + 1) * 10L }
            client.on(TdApi.GetForumTopics::class, page(*topics.toTypedArray()))
            val repository = repository()
            observed(repository)
            repository.loadMore(FORUM)
            val second = CompletableDeferred<Unit>()
            client.on(TdApi.GetForumTopics::class) {
                val isFirst = client.sentOf<TdApi.GetForumTopics>().size % 2 == 0
                if (!isFirst) second.await()
                val found = (if (isFirst) topics.take(100) else topics.drop(100)).toTypedArray()
                report(*found)
                page(*found)
            }
            takeAway(*messages, fromCache = true)
            runCurrent()

            takeAway(*messages.copyOf(100), fromCache = true)
            second.complete(Unit)
            runCurrent()
            assertEquals(3, client.sentOf<TdApi.GetForumTopics>().size)

            advanceTimeBy(60.minutes)
            assertEquals(5, client.sentOf<TdApi.GetForumTopics>().size)
            assertTrue(single().isEmpty())
        }

    @Test
    fun `a deleted last message is replaced, though its first fetches fail`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2)))
            client.on(TdApi.GetForumTopic::class, TdResult.Failure(TdError(500, "Internal")))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)
            takeAway(20, fromCache = false)
            runCurrent()
            assertEquals(listOf(2, 2), single())

            client.on(
                TdApi.GetForumTopic::class,
                TdResult.Success(topic(2).apply { lastMessage = messageInTwo(19) }),
            )
            advanceTimeBy(60.minutes)
            val newest = topics().topics.single { it.id == 2 }.lastMessage
            assertEquals(19L, newest?.id)
            assertEquals(listOf(2, 2, 2), single())
        }

    @Test
    fun `one dropped topic is fetched once, whoever opens it meanwhile`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2)))
            client.on(TdApi.GetForumTopic::class) {
                answer.await()
                TdResult.Success(topic(2))
            }
            val repository = repository()
            observed(repository)
            repository.loadMore(FORUM)

            takeAway(20, fromCache = true)
            runCurrent()
            repeat(3) { backgroundScope.launch { repository.topic(FORUM, 2).collect {} } }
            runCurrent()
            answer.complete(Unit)
            runCurrent()

            assertEquals(listOf(2), single())
        }

    @Test
    fun `a message deleted while the dropped topics are on their way does not come back`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            val before = arrayOf(topic(GENERAL), topic(2), topic(3))
            client.on(TdApi.GetForumTopics::class, page(*before))
            // TDLib answers a forum's requests one after the other.
            client.on(TdApi.GetForumTopic::class) {
                answer.await()
                TdResult.Success(topic(2).apply { lastMessage = messageInTwo(19) })
            }
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)
            client.on(TdApi.GetForumTopics::class) {
                answer.await()
                page(*before)
            }
            takeAway(10, 20, 30, fromCache = true)
            runCurrent()

            takeAway(20, fromCache = false)
            runCurrent()
            answer.complete(Unit)
            runCurrent()

            val newest = topics().topics.single { it.id == 2 }.lastMessage
            assertEquals(19L, newest?.id)
        }

    @Test
    fun `topics that failed to come back are asked for again when the forum is opened`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2), topic(3)))
            val repository = repository()
            repository.loadMore(FORUM)
            client.on(TdApi.GetForumTopics::class, TdResult.Failure(TdError(500, "Internal")))
            takeAway(10, 20, 30, fromCache = true)
            advanceTimeBy(60.minutes)
            assertEquals(4, client.sentOf<TdApi.GetForumTopics>().size)

            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2), topic(3)))
            observed(repository)
            runCurrent()
            assertEquals(5, client.sentOf<TdApi.GetForumTopics>().size)
        }

    @Test
    fun `topics deleted on another device leave the list once TDLib does not find them`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2), topic(3), topic(4)))
            client.on(TdApi.GetForumTopic::class, TdResult.Failure(TdError(404, "Not Found")))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)

            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2)))
            repeat(2) {
                takeAway(10, 20, 30, 40, fromCache = true)
                runCurrent()
            }

            assertEquals(listOf(GENERAL, 2), topics().topics.map { it.id })
            assertEquals(listOf(3, 4), single())
        }

    @Test
    fun `a topic read while a page is on its way stays read, and is fetched once`() =
        runTest {
            val before = arrayOf(topic(GENERAL), topic(2, unread = 1, readUpTo = 12), topic(3))
            client.on(TdApi.GetForumTopics::class, page(*before))
            val fetched = CompletableDeferred<Unit>()
            client.on(TdApi.GetForumTopic::class) {
                fetched.await()
                TdResult.Success(topic(2, readUpTo = 20))
            }
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)
            val answer = CompletableDeferred<Unit>()
            client.on(TdApi.GetForumTopics::class) {
                answer.await()
                report(*before)
                page(*before)
            }
            takeAway(10, 30, fromCache = true)
            runCurrent()

            report(topic(2, readUpTo = 20))
            answer.complete(Unit)
            runCurrent()

            assertEquals(0, topics().topics.single { it.id == 2 }.unreadCount)
            fetched.complete(Unit)
            runCurrent()
            assertEquals(listOf(2), single())
        }

    @Test
    fun `an answer that takes back what was read before it was asked for is taken as it is`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2, unread = 5, readUpTo = 12)))
            givesAndReports(topic(2, unread = 5, readUpTo = 12))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)

            report(topic(2, readUpTo = 15))
            runCurrent()

            assertEquals(12L, topics().topics.single { it.id == 2 }.lastReadInboxMessageId)
            assertEquals(listOf(2), single())
        }

    @Test
    fun `a topic read in part while a page is on its way is fetched once for its count`() =
        runTest {
            val before = arrayOf(topic(GENERAL), topic(2, unread = 5, readUpTo = 12), topic(3))
            client.on(TdApi.GetForumTopics::class, page(*before))
            givesAndReports(topic(2, unread = 3, readUpTo = 15))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)
            val answer = CompletableDeferred<Unit>()
            client.on(TdApi.GetForumTopics::class) {
                answer.await()
                report(*before)
                page(*before)
            }
            takeAway(10, 30, fromCache = true)
            runCurrent()

            report(topic(2, readUpTo = 15))
            answer.complete(Unit)
            runCurrent()

            assertEquals(3, topics().topics.single { it.id == 2 }.unreadCount)
            assertEquals(listOf(2), single())
        }

    @Test
    fun `a message that came while a page was on its way stays the newest and unread`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            val before = arrayOf(topic(GENERAL), topic(2), topic(3))
            client.on(TdApi.GetForumTopics::class, page(*before))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)
            client.on(TdApi.GetForumTopics::class) {
                answer.await()
                page(*before)
            }
            takeAway(10, 30, fromCache = true)
            runCurrent()

            client.emit(TdApi.UpdateNewMessage(messageInTwo(25)))
            givesAndReports(topic(2, unread = 1).apply { lastMessage = messageInTwo(25) })
            answer.complete(Unit)
            runCurrent()

            val two = topics().topics.single { it.id == 2 }
            assertEquals(25L, two.lastMessage?.id)
            assertEquals(1, two.unreadCount)
        }

    @Test
    fun `messages read elsewhere before they came here are not unread`() =
        runTest {
            client.on(TdApi.GetForumTopics::class, page(topic(GENERAL), topic(2, unread = 1, readUpTo = 12)))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)

            report(topic(2, readUpTo = 22))
            listOf(21L, 22L, 23L).forEach { id ->
                client.emit(TdApi.UpdateNewMessage(messageInTwo(id)))
            }
            runCurrent()

            assertEquals(1, topics().topics.single { it.id == 2 }.unreadCount)
            assertTrue(single().isEmpty())
        }

    @Test
    fun `the topics of a page are not fetched one by one, though TDLib reports each before the page`() =
        runTest {
            val general = topic(GENERAL)
            val topics = arrayOf(general, topic(2, unread = 4, readUpTo = 12), topic(3))
            client.on(TdApi.GetForumTopics::class) {
                report(*topics)
                page(*topics)
            }
            val repository = repository()
            val list = observed(repository)

            repository.loadMore(FORUM)
            runCurrent()

            assertEquals(setOf(1, 2, 3), list().topics.map { it.id }.toSet())
            assertTrue(client.sentOf<TdApi.GetForumTopic>().isEmpty())
        }

    @Test
    fun `a topic reported while a page loads is fetched once the page left it out`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            client.on(TdApi.GetForumTopics::class) {
                answer.await()
                page(topic(GENERAL), topic(2))
            }
            givesAndReports(topic(9))
            val repository = repository()
            val topics = observed(repository)
            val load = launch { repository.loadMore(FORUM) }
            runCurrent()

            report(topic(2), topic(9))
            runCurrent()
            assertTrue(client.sentOf<TdApi.GetForumTopic>().isEmpty())

            answer.complete(Unit)
            load.join()
            runCurrent()
            assertEquals(listOf(9), client.sentOf<TdApi.GetForumTopic>().map { it.forumTopicId })
            assertEquals(setOf(1, 2, 9), topics().topics.map { it.id }.toSet())
        }

    private companion object {
        const val FORUM = -100L
        const val GENERAL = 1
    }
}
