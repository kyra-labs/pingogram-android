package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewChat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewMessage
import dev.kyralabs.pingogram.core.testing.inTopic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/**
 * TDLib told that a forum is read once all its topics are ([ForumReads], issue 1587), with the real chats and topics
 * over a [FakeTdlibClient] that counts as TDLib does: reading a topic leaves the chat's count, `force_read` lowers it
 * to the messages newer than the one it names.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ForumReadsTest {
    private val client = FakeTdlibClient()

    /** The forum's topics as TDLib has them, by id, and its messages without a read of the whole chat, by id. */
    private val topics = linkedMapOf(GENERAL to topic(GENERAL, last = 10), 5 to topic(5, last = 50, unread = 3))
    private val unread = sortedSetOf(48L, 49L, 50L)

    /** Whether the chat's count follows the request, as Telegram may leave it. */
    private var countFollows = true

    /** What the newest message, the one viewed, still has unread. */
    private var viewed: TdApi.Message.() -> Unit = {}

    private suspend fun TestScope.repositories(): Pair<TdlibChatRepository, TdlibForumTopicRepository> {
        client.on(TdApi.GetForumTopics::class) { page() }
        client.on(TdApi.GetForumTopic::class) { TdResult.Success(topics.getValue(it.forumTopicId)) }
        client.on(TdApi.GetMessageLocally::class) { TdResult.Success(message(id = it.messageId).apply(viewed)) }
        client.on(TdApi.ViewMessages::class) { view(it) }
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        val reads = ForumReads(client, chats, backgroundScope, testScheduler.timeSource)
        val forums = TdlibForumTopicRepository(client, backgroundScope, reads)
        client.emit(updateNewChat(chat(id = FORUM, unreadCount = unread.size, lastMessage = message(id = 50))))
        return chats to forums
    }

    /** The [repositories] with the forum's topic list open and loaded. */
    private suspend fun TestScope.openForum() =
        repositories().also { (_, forums) ->
            open(forums.topics(FORUM))
            forums.loadMore(FORUM)
        }

    private fun page(
        shown: Collection<TdApi.ForumTopic> = topics.values,
        total: Int = shown.size,
        next: Int = 0,
    ) = TdResult.Success(TdApi.ForumTopics(total, shown.toTypedArray(), next, next.toLong(), next))

    private suspend fun view(request: TdApi.ViewMessages): TdResult<TdApi.Ok> {
        if (countFollows) {
            unread.removeIf { it <= request.messageIds.single() }
            client.emit(TdApi.UpdateChatReadInbox(FORUM, request.messageIds.single(), unread.size))
        }
        return TdResult.Success(TdApi.Ok())
    }

    /** The person reads topic [id] to its newest message: TDLib changes the topic alone. */
    private suspend fun TestScope.read(id: Int) {
        val last = topics.getValue(id).lastMessage!!.id
        topics[id] = topic(id, last)
        client.emit(TdApi.UpdateForumTopic(FORUM, id, false, last, 0, 0, 0, 0, TdApi.ChatNotificationSettings(), null))
        runCurrent()
    }

    /** Message [id] comes in topic [topicId], and counts in the chat. */
    private suspend fun TestScope.arrives(
        id: Long,
        topicId: Int,
    ) {
        topics[topicId]?.let { topics[topicId] = topic(topicId, id, unread = it.unreadCount + 1, lastRead = 1) }
        unread += id
        val message = incoming(id, topicId)
        client.emit(updateNewMessage(message))
        client.emit(TdApi.UpdateChatLastMessage(FORUM, message, emptyArray()))
        client.emit(TdApi.UpdateChatReadInbox(FORUM, 1, unread.size))
        runCurrent()
    }

    private fun TestScope.open(flow: Flow<*>): Job = backgroundScope.launch { flow.collect {} }.also { runCurrent() }

    /** The messages TDLib was told the forum is read up to. */
    private fun told(): List<Long> =
        client.sentOf<TdApi.ViewMessages>().map {
            assertEquals(FORUM to true, it.chatId to it.forceRead)
            it.messageIds.single()
        }

    private suspend fun TdlibChatRepository.forum(): Chat = checkNotNull(chat(FORUM).first())

    @Test
    fun `the forum is read once its last unread topic is, up to the topics' newest message`() =
        runTest {
            val (chats, forums) = openForum()
            open(forums.topic(FORUM, 5))
            assertEquals(emptyList<Long>(), told())

            read(5)

            assertEquals(listOf(50L), told())
            assertEquals(0, chats.forum().unreadCount)
        }

    @Test
    fun `a topic opened straight from the chat list counts as the forum opened`() =
        runTest {
            val (_, forums) = repositories()
            open(forums.recentTopics(FORUM, flowOf(unread.size)))
            open(forums.topic(FORUM, 5))

            read(5)

            assertEquals(listOf(50L), told())
        }

    @Test
    fun `nothing is sent while a page of topics is missing`() =
        runTest {
            val (_, forums) = repositories()
            val first = page(total = 3, next = 9)
            client.on(TdApi.GetForumTopics::class) { if (it.offsetMessageId == 0L) first else page() }
            open(forums.topics(FORUM))
            forums.loadMore(FORUM)
            read(5)
            assertEquals(emptyList<Long>(), told())

            topics[4] = topic(4, last = 40)
            forums.loadMore(FORUM)
            runCurrent()

            assertEquals(listOf(50L), told())
        }

    @Test
    fun `a last message of the chat that no topic knows yet stays unread`() =
        runTest {
            val (chats, forums) = openForum()
            unread += 60
            client.emit(TdApi.UpdateChatLastMessage(FORUM, incoming(60, topicId = 4), emptyArray()))
            client.emit(TdApi.UpdateChatReadInbox(FORUM, 1, unread.size))

            read(5)

            assertEquals(listOf(50L), told())
            assertEquals(1, chats.forum().unreadCount)
        }

    @Test
    fun `a forum that counts nothing unread is told nothing`() =
        runTest {
            unread.clear()
            val (_, forums) = openForum()

            read(5)

            assertEquals(emptyList<Long>(), told())
        }

    @Test
    fun `a message that comes meanwhile stays unread`() =
        runTest {
            val (chats, forums) = repositories()
            val looked = CompletableDeferred<Unit>()
            client.on(TdApi.ViewMessages::class) {
                looked.await()
                view(it)
            }
            open(forums.topics(FORUM))
            forums.loadMore(FORUM)
            read(5)

            arrives(id = 60, topicId = 5)
            looked.complete(Unit)
            runCurrent()

            assertEquals(listOf(50L), told())
            assertEquals(1, chats.forum().unreadCount)
        }

    @Test
    fun `a forum marked as unread by hand keeps its mark and its count`() =
        runTest {
            val (_, forums) = openForum()
            client.emit(TdApi.UpdateChatIsMarkedAsUnread(FORUM, true))
            read(5)
            assertEquals(emptyList<Long>(), told())

            client.emit(TdApi.UpdateChatIsMarkedAsUnread(FORUM, false))
            runCurrent()

            assertEquals(listOf(50L), told())
        }

    @Test
    fun `an unread mention, reaction or poll vote of the newest message is left as it is`() =
        runTest {
            val marks =
                listOf<TdApi.Message.() -> Unit>(
                    { containsUnreadMention = true },
                    { unreadReactions = arrayOf(TdApi.UnreadReaction()) },
                    { containsUnreadPollVotes = true },
                )
            val (_, forums) = repositories()
            read(5)
            marks.forEach { mark ->
                viewed = mark
                val screen = open(forums.topics(FORUM))
                forums.loadMore(FORUM)
                runCurrent()
                assertEquals(emptyList<Long>(), told())
                screen.cancel()
            }

            // Once it is read too, the chat's count of them changes.
            open(forums.topics(FORUM))
            viewed = {}
            client.emit(TdApi.UpdateChatUnreadReactionCount(FORUM, 1))
            runCurrent()
            assertEquals(listOf(50L), told())
        }

    @Test
    fun `a count that stays is not asked for again until a new message is read`() =
        runTest {
            countFollows = false
            val (_, forums) = repositories()
            val screen = open(forums.topics(FORUM))
            forums.loadMore(FORUM)
            read(5)
            client.emit(TdApi.UpdateChatReadInbox(FORUM, 1, 4))
            screen.cancel()
            open(forums.topics(FORUM))
            open(forums.topic(FORUM, 5))
            assertEquals(listOf(50L), told())

            arrives(id = 60, topicId = 5)
            assertEquals(listOf(50L), told())
            read(5)

            assertEquals(listOf(50L, 60L), told())
        }

    @Test
    fun `one request at a time, the next once it is answered`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            val (_, forums) = repositories()
            client.on(TdApi.ViewMessages::class) {
                answer.await()
                TdResult.Success(TdApi.Ok())
            }
            open(forums.topics(FORUM))
            open(forums.topic(FORUM, 5))
            forums.loadMore(FORUM)
            read(5)
            arrives(id = 60, topicId = 5)
            read(5)
            assertEquals(listOf(50L), told())

            answer.complete(Unit)
            runCurrent()

            assertEquals(listOf(50L, 60L), told())
        }

    @Test
    fun `waits as long as Telegram asks, and then for the forum to be opened again`() =
        runTest {
            val (chats, forums) = repositories()
            client.on(TdApi.ViewMessages::class, TdResult.Failure(TdError(429, "Too Many Requests: retry after 30")))
            open(forums.topics(FORUM))
            forums.loadMore(FORUM)
            read(5)
            client.on(TdApi.ViewMessages::class) { view(it) }

            advanceTimeBy(29.seconds)
            open(forums.topics(FORUM))
            assertEquals(listOf(50L), told())
            advanceTimeBy(2.seconds)
            assertEquals(listOf(50L), told())
            open(forums.topics(FORUM))

            assertEquals(listOf(50L, 50L), told())
            assertEquals(0, chats.forum().unreadCount)
        }

    @Test
    fun `a forum that already keeps a count is repaired once it is opened, not by the chat list`() =
        runTest {
            read(5)
            val (chats, forums) = repositories()
            // The chat list alone, as the app starts, loads the topics and asks for nothing.
            open(forums.recentTopics(FORUM, flowOf(unread.size)))
            assertEquals(1, client.sentOf<TdApi.GetForumTopics>().size)
            assertEquals(emptyList<Long>(), told())

            open(forums.topics(FORUM))

            assertEquals(listOf(50L), told())
            assertEquals(0, chats.forum().unreadCount)
        }

    @Test
    fun `nothing is sent once the forum is closed`() =
        runTest {
            val (_, forums) = repositories()
            open(forums.recentTopics(FORUM, flowOf(unread.size)))
            open(forums.topics(FORUM)).cancel()

            // Read on another device.
            read(5)

            assertEquals(emptyList<Long>(), told())
        }
}
