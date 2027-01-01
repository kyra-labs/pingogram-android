package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.ForumTopicList
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.inTopic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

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
        order: Long = 0,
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
        order,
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
    fun `a topic pinned elsewhere is fetched once, for its order`() =
        runTest {
            client.on(
                TdApi.GetForumTopics::class,
                page(topic(GENERAL), topic(2, unread = 4)),
            )
            givesAndReports(topic(2, unread = 4, isPinned = true, order = 7))
            val repository = repository()
            val topics = observed(repository)
            repository.loadMore(FORUM)

            report(topic(2, isPinned = true))
            runCurrent()

            assertEquals(7L, topics().topics.single { it.id == 2 }.order)
            assertEquals(1, client.sentOf<TdApi.GetForumTopic>().size)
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
