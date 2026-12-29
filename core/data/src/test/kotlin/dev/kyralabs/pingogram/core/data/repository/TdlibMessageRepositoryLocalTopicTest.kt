package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import dev.kyralabs.pingogram.core.testing.inTopic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A forum topic's messages from those of the whole forum on the device (`docs/PERFORMANCE.md` §3): shown without the
 * server where they hold the place asked for and about a screenful around it, and never with something missing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryLocalTopicTest {
    private val client = FakeTdlibClient()

    /**
     * The forum's messages 1 to [newest], of which the device has those in [local]; topic [TOPIC]'s where [ofTopic].
     * The first answer of the device holds [first] messages at most. TDLib knows of the forum's messages up to
     * [caughtUpTo].
     */
    private fun serve(
        newest: Long,
        local: LongRange,
        first: Int = Int.MAX_VALUE,
        createdAt: Long? = null,
        caughtUpTo: Long = newest,
        ofTopic: (Long) -> Boolean = { it % 2 == 0L },
    ) {
        fun forumMessage(id: Long) =
            message(id = id, chatId = FORUM)
                .inTopic(TdApi.MessageTopicForum(if (ofTopic(id)) TOPIC else OTHER))
                .also { if (id == createdAt) it.content = TdApi.MessageForumTopicCreated().apply { name = "Trips" } }
        client.on(TdApi.GetChat::class) {
            TdResult.Success(chat(id = FORUM).also { it.lastMessage = forumMessage(caughtUpTo) })
        }
        client.on(TdApi.GetChatHistory::class) { request ->
            check(request.onlyLocal) { "The whole forum's history is only read on the device" }
            // As TDLib does: nothing for a place it has no message at or before.
            val from = if (request.fromMessageId == 0L) local.last + 1 else request.fromMessageId
            val page = if (from < local.first) emptyList() else page(local, from, request.offset, request.limit)
            val ids = if (client.sentOf<TdApi.GetChatHistory>().size == 1) page.take(first) else page
            TdResult.Success(messages(*ids.map(::forumMessage).toTypedArray()))
        }
        client.on(TdApi.GetForumTopicHistory::class) { request ->
            val from = if (request.fromMessageId == 0L) newest + 1 else request.fromMessageId
            val all = (1..newest).filter(ofTopic)
            val newer = all.filter { it >= from }.take(-request.offset)
            val ids = (newer.reversed() + all.filter { it < from }.sortedDescending()).take(request.limit)
            TdResult.Success(messages(*ids.map(::forumMessage).toTypedArray()))
        }
        client.on(TdApi.GetForumTopic::class) {
            TdResult.Success(
                TdApi.ForumTopic().also { topic -> topic.lastMessage = forumMessage((1..newest).last(ofTopic)) },
            )
        }
    }

    private fun page(
        ids: LongRange,
        from: Long,
        offset: Int,
        limit: Int,
    ): List<Long> {
        val newest = minOf(ids.last, from - 1 - offset)
        return (newest downTo ids.first).take(limit)
    }

    private fun TestScope.repository(topics: TdlibForumTopicRepository? = null) =
        TdlibMessageRepository(
            client,
            backgroundScope,
            SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
            forumTopics = topics,
        )

    /** As [repository], once the forum's topics came from the server, with message [last] as the topic's last. */
    private suspend fun TestScope.repositoryKnowing(last: Long): TdlibMessageRepository {
        val topic =
            TdApi.ForumTopic().apply {
                info =
                    TdApi.ForumTopicInfo().apply {
                        chatId = FORUM
                        forumTopicId = TOPIC
                        name = "Trips"
                        icon = TdApi.ForumTopicIcon(0, 0)
                        creatorId = TdApi.MessageSenderUser(1)
                        // Else the hidden one every forum has is asked for.
                        isGeneral = true
                    }
                lastMessage = message(id = last, chatId = FORUM).inTopic(TdApi.MessageTopicForum(TOPIC))
                notificationSettings = TdApi.ChatNotificationSettings()
            }
        client.on(TdApi.GetForumTopics::class, TdResult.Success(TdApi.ForumTopics(1, arrayOf(topic), 0, 0, 0)))
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        val topics = TdlibForumTopicRepository(client, backgroundScope, ForumReads(client, chats, backgroundScope))
        backgroundScope.launch { topics.recentTopics(FORUM, flowOf(0)).collect {} }
        topics.loadMore(FORUM)
        runCurrent()
        return repository(topics)
    }

    private suspend fun TdlibMessageRepository.snapshot(): ChatHistory = history(FORUM, FORUM_TOPIC).first()

    private val ChatHistory.ids get() = messages.map { it.id }

    private val serverRequests get() = client.sentOf<TdApi.GetForumTopicHistory>().size

    /** The history holds the topic's messages without gaps, each a message further than the last. */
    private fun ChatHistory.assertWithoutGaps(ofTopic: (Long) -> Boolean = { it % 2 == 0L }) =
        assertEquals((ids.last()..ids.first()).filter(ofTopic).reversed(), ids)

    @Test
    fun `a topic's newest messages on the device show without the server`() =
        runTest {
            serve(newest = 500, local = 300L..500L)
            val repository = repository()

            assertEquals(Outcome.Success(Unit), repository.loadNewest(FORUM, FORUM_TOPIC))

            val history = repository.snapshot()
            assertEquals(500L, history.ids.first())
            assertTrue(history.ids.size >= SCREENFUL)
            assertTrue(history.reachedEnd)
            assertFalse(history.reachedStart)
            history.assertWithoutGaps()
            assertEquals(0, serverRequests)
        }

    @Test
    fun `a first answer of a single message, as TDLib often gives, is read on from`() =
        runTest {
            serve(newest = 500, local = 300L..500L, first = 1)
            val repository = repository()

            repository.loadNewest(FORUM, FORUM_TOPIC)

            assertTrue(repository.snapshot().ids.size >= SCREENFUL)
            repository.snapshot().assertWithoutGaps()
            assertEquals(0, serverRequests)
        }

    @Test
    fun `a short topic on the device ends at the message that created it`() =
        runTest {
            serve(newest = 500, local = 300L..500L, ofTopic = { it in 490L..497L }, createdAt = 490)
            val repository = repository()

            repository.loadNewest(FORUM, FORUM_TOPIC)

            val history = repository.snapshot()
            assertEquals((497L downTo 490L).toList(), history.ids)
            assertTrue(history.reachedStart && history.reachedEnd)
            assertEquals(0, serverRequests)
        }

    @Test
    fun `too few on the device for a screen come from the server`() =
        runTest {
            serve(newest = 500, local = 480L..500L)
            val repository = repository()

            repository.loadNewest(FORUM, FORUM_TOPIC)

            assertEquals(1, serverRequests)
            repository.snapshot().assertWithoutGaps()
        }

    @Test
    fun `a topic that is all there is in the forum loads no more than a page at once`() =
        runTest {
            serve(newest = 500, local = 1L..500L, ofTopic = { true })
            val repository = repository()

            repository.loadNewest(FORUM, FORUM_TOPIC)

            assertEquals(50, repository.snapshot().ids.size)
        }

    @Test
    fun `a topic few write in is not searched for on the device to the end`() =
        runTest {
            serve(newest = 5_000, local = 1L..5_000L, ofTopic = { it % 100 == 0L })
            val repository = repository()

            repository.loadNewest(FORUM, FORUM_TOPIC)

            assertEquals(1, serverRequests)
            assertEquals(1, client.sentOf<TdApi.GetChatHistory>().size)
        }

    @Test
    fun `the messages around a place on the device show without the server`() =
        runTest {
            serve(newest = 500, local = 200L..500L)
            val repository = repository()

            repository.loadAround(FORUM, 350, FORUM_TOPIC)

            val history = repository.snapshot()
            assertTrue(history.ids.count { it > 350 } >= SCREENFUL)
            assertTrue(350L in history.ids)
            assertTrue(history.ids.count { it < 350 } >= SCREENFUL / 2, "Some show above the place")
            assertFalse(history.reachedEnd)
            history.assertWithoutGaps()
            assertEquals(0, serverRequests)
        }

    @Test
    fun `around a place near the end the messages on the device reach the end`() =
        runTest {
            serve(newest = 500, local = 200L..500L)
            val repository = repository()

            repository.loadAround(FORUM, 496, FORUM_TOPIC)

            val history = repository.snapshot()
            assertEquals(500L, history.ids.first())
            assertTrue(history.reachedEnd)
            assertTrue(history.ids.size >= SCREENFUL)
            assertEquals(0, serverRequests)
        }

    @Test
    fun `a place the device has nothing at comes from the server`() =
        runTest {
            serve(newest = 500, local = 400L..500L)
            val repository = repository()

            repository.loadAround(FORUM, 350, FORUM_TOPIC)

            assertEquals(1, serverRequests)
            assertTrue(350L in repository.snapshot().ids)
        }

    @Test
    fun `older and newer pages come from the device while it has them, then from the server`() =
        runTest {
            serve(newest = 500, local = 200L..500L)
            val repository = repository()
            repository.loadAround(FORUM, 350, FORUM_TOPIC)

            repository.loadNewer(FORUM, FORUM_TOPIC)
            repository.loadOlder(FORUM, FORUM_TOPIC)
            assertEquals(0, serverRequests)
            repository.snapshot().assertWithoutGaps()

            repeat(4) { repository.loadOlder(FORUM, FORUM_TOPIC) }
            assertTrue(serverRequests > 0)
            assertTrue(repository.snapshot().ids.last() < 200)
            repository.snapshot().assertWithoutGaps()
        }

    @Test
    fun `newest messages the app knows of but TDLib has not caught up with come from the server`() =
        runTest {
            serve(newest = 600, local = 300L..500L, caughtUpTo = 500)
            val repository = repositoryKnowing(last = 600)

            repository.loadNewest(FORUM, FORUM_TOPIC)

            assertEquals(1, serverRequests)
            val history = repository.snapshot()
            assertEquals(600L, history.ids.first())
            assertTrue(history.reachedEnd)
            history.assertWithoutGaps()
        }

    @Test
    fun `a screenful after a place shows from a device that is behind, without claiming the end`() =
        runTest {
            serve(newest = 600, local = 200L..500L, caughtUpTo = 500)
            val repository = repositoryKnowing(last = 600)

            repository.loadAround(FORUM, 440, FORUM_TOPIC)

            assertEquals(0, serverRequests)
            assertEquals(500L, repository.snapshot().ids.first(), "All the device has")
            assertFalse(repository.snapshot().reachedEnd)

            repository.loadNewer(FORUM, FORUM_TOPIC)
            assertEquals(1, serverRequests)
            assertTrue(repository.snapshot().ids.first() > 500)
            repository.snapshot().assertWithoutGaps()
        }

    @Test
    fun `a place near the end of a device that is behind comes from the server`() =
        runTest {
            serve(newest = 600, local = 200L..500L, caughtUpTo = 500)
            val repository = repositoryKnowing(last = 600)

            repository.loadAround(FORUM, 496, FORUM_TOPIC)

            assertEquals(1, serverRequests)
            val history = repository.snapshot()
            assertTrue(496L in history.ids && history.ids.first() > 500)
            history.assertWithoutGaps()
        }

    @Test
    fun `while the server takes long, the newest messages show unless the device is behind`() =
        runTest {
            for ((knownLast, shows) in listOf(500L to true, 600L to false)) {
                serve(newest = 600, local = 300L..500L, caughtUpTo = 500)
                client.on(TdApi.GetForumTopicHistory::class) { awaitCancellation() }
                val repository = repositoryKnowing(last = knownLast)
                backgroundScope.launch { repository.loadAround(FORUM, 100, FORUM_TOPIC) }
                runCurrent()

                assertEquals(shows, repository.previewNewest(FORUM, FORUM_TOPIC), "Known: $knownLast")

                assertEquals(if (shows) 500L else null, repository.snapshot().ids.firstOrNull())
            }
        }

    private companion object {
        const val FORUM = -100L
        const val TOPIC = 7
        const val OTHER = 8
        val FORUM_TOPIC = MessageTopic.Forum(TOPIC)

        /** As many messages as fill about a screen. */
        const val SCREENFUL = 20
    }
}
