package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.data.mapper.toForumTopic
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.pendingState
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewMessage
import dev.kyralabs.pingogram.core.testing.inTopic
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * When the topics cache knows that a whole forum is read, and up to which message ([ForumState.readUpTo]): never while
 * a topic has unread messages, or could have some that the app was not told of ([ForumUnknowns]).
 */
class ForumUnknownsTest {
    private val general = topic(GENERAL, last = 10)

    /** A page of [topics] after what is loaded; [total] topics in all, so more pages follow if it is higher. */
    private fun TopicCache.page(
        vararg topics: TdApi.ForumTopic,
        total: Int = topics.size,
    ): TopicCache {
        val from = forums[FORUM]?.next ?: PageOffsets.FIRST
        return withPage(FORUM, TdApi.ForumTopics(total, arrayOf(*topics), from.date + 1, 1, 1), from)
    }

    private fun TopicCache.read(
        id: Int,
        upTo: Long,
    ) = reduce(TdApi.UpdateForumTopic(FORUM, id, false, upTo, 0, 0, 0, 0, TdApi.ChatNotificationSettings(), null))

    private fun TopicCache.lastMessage(message: TdApi.Message?) =
        reduce(TdApi.UpdateChatLastMessage(FORUM, message, emptyArray()))

    private val TopicCache.readUpTo get() = forums[FORUM]?.readUpTo()

    @Test
    fun `a forum is read up to its topics' newest message once none has unread messages`() {
        val cache = TopicCache().page(general, topic(5, last = 50, unread = 2), topic(4, last = 40))
        assertNull(cache.readUpTo)

        assertEquals(50, cache.read(5, upTo = 50).readUpTo)
    }

    @Test
    fun `an own message still being sent is not the newest`() {
        val sending = message(id = 90, chatId = FORUM, isOutgoing = true, sendingState = pendingState())
        val cache = TopicCache().page(general, topic(5, last = 50))

        assertEquals(50, cache.reduce(updateNewMessage(sending.inTopic(TdApi.MessageTopicForum(5)))).readUpTo)
    }

    @Test
    fun `not known before every page is loaded and General is there`() {
        val first = TopicCache().page(general, topic(5, last = 50), total = 3)
        assertNull(first.readUpTo)
        assertEquals(50, first.page(topic(4, last = 40), total = 3).readUpTo)

        assertNull(TopicCache().page(topic(5, last = 50)).readUpTo)
        // Topics fetched one by one, as an open topic is, say nothing of the others.
        val fetched = listOf(general, topic(5, last = 50)).map { it.toForumTopic() }
        assertNull(fetched.fold(TopicCache().observing(FORUM), TopicCache::putting).readUpTo)
    }

    @Test
    fun `not known when the last page counts a topic that no page listed`() {
        // A hidden General is fetched apart: it makes up the number, and hides that a topic is missing.
        val cache =
            TopicCache()
                .page(topic(5, last = 50), total = 3)
                .putting(general.toForumTopic())
                .page(topic(4, last = 40), total = 3)

        assertNull(cache.readUpTo)
    }

    @Test
    fun `not known while a message in a topic that is not loaded may be unread`() {
        val cache = TopicCache().page(general, topic(5, last = 50)).reduce(updateNewMessage(incoming(60, topicId = 6)))
        assertNull(cache.readUpTo)

        assertNull(cache.putting(topic(6, last = 60, unread = 1).toForumTopic()).readUpTo)
        assertEquals(60, cache.putting(topic(6, last = 60).toForumTopic()).readUpTo)
    }

    @Test
    fun `an own message in a topic that is not loaded says that the topic is missing`() {
        val own = message(id = 60, chatId = FORUM, isOutgoing = true).inTopic(TdApi.MessageTopicForum(6))
        val cache = TopicCache().page(general, topic(5, last = 50)).reduce(updateNewMessage(own))
        assertNull(cache.readUpTo)

        assertEquals(60, cache.putting(topic(6, last = 60).toForumTopic()).readUpTo)
    }

    @Test
    fun `a topic fetched before its newest message came does not make it read`() {
        val fetched = topic(4, last = 40).toForumTopic()
        val cache =
            TopicCache()
                .page(general, topic(5, last = 50), topic(4, last = 40))
                .reduce(updateNewMessage(incoming(45, topicId = 4)))
                .putting(fetched)
        assertNull(cache.readUpTo)

        assertEquals(50, cache.read(4, upTo = 45).readUpTo)
    }

    @Test
    fun `a topic whose last message is not known keeps its unread messages`() {
        val cache = TopicCache().page(general, topic(5, last = null, unread = 3), topic(4, last = 40))

        // TDLib reports the topic for another reason, such as its notifications.
        assertNull(cache.read(5, upTo = 1).readUpTo)
    }

    @Test
    fun `not known once TDLib skipped messages after a long time offline`() {
        val cache =
            TopicCache()
                .page(general, topic(5, last = 50))
                .lastMessage(null)
                .reduce(updateNewMessage(incoming(90, topicId = 5)))
                .lastMessage(incoming(90, topicId = 5))
                .read(5, upTo = 90)

        assertNull(cache.readUpTo)
    }

    @Test
    fun `a deleted message leaves nothing to read, and no gap`() {
        val cache =
            TopicCache()
                .page(general, topic(5, last = 50))
                .reduce(updateNewMessage(incoming(60, topicId = GENERAL)))
                .lastMessage(null)
                .reduce(TdApi.UpdateDeleteMessages(FORUM, longArrayOf(60), true, false))
                .lastMessage(incoming(50, topicId = 5))
                .putting(general.toForumTopic())

        assertEquals(50, cache.readUpTo)
    }
}
