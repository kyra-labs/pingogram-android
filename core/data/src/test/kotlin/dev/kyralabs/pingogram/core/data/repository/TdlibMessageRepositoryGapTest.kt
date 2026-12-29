package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateDeleteMessages
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewMessage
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
 * [TdlibMessageRepository] when TDLib missed more messages of a group or channel than it catches up on: it says that
 * the chat has no last message, then sends only the newest one (`updates.channelDifferenceTooLong`). The messages
 * between are missing, so the histories no longer reach the end, and newer pages bring them. TDLib says the same when
 * the last message is deleted and it does not have the one before, or the history is cleared.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibMessageRepositoryGapTest {
    private val client = FakeTdlibClient()

    /** The chat's messages on the server, oldest first. */
    private var ids: List<Long> = (1L..NEWEST).toList()

    /** Holds back the answers to the history requests until it completes. */
    private var held = CompletableDeferred(Unit)

    private fun TestScope.repository(): TdlibMessageRepository {
        client.on(TdApi.GetChat::class) {
            val last = ids.lastOrNull()?.let { id -> message(id = id, chatId = CHAT) }
            TdResult.Success(TdApiFixtures.chat(id = CHAT, lastMessage = last))
        }
        client.on(TdApi.GetChatHistory::class) {
            // Nothing on the device: every page comes from the server.
            if (it.onlyLocal) {
                TdResult.Success(messages())
            } else {
                page(it.fromMessageId, it.offset, it.limit, topic = null)
            }
        }
        client.on(TdApi.GetForumTopicHistory::class) {
            page(it.fromMessageId, it.offset, it.limit, TdApi.MessageTopicForum(it.forumTopicId))
        }
        client.on(TdApi.GetMessageThreadHistory::class) {
            page(it.fromMessageId, it.offset, it.limit, TdApi.MessageTopicThread(it.messageId))
        }
        client.on(TdApi.GetForumTopic::class) {
            val last = message(id = ids.last(), chatId = CHAT)
            TdResult.Success(TdApi.ForumTopic().apply { lastMessage = last })
        }
        client.on(TdApi.GetMessageThread::class) {
            val replies = TdApi.MessageReplyInfo().apply { lastMessageId = ids.last() }
            TdResult.Success(TdApi.MessageThreadInfo().apply { replyInfo = replies })
        }
        return TdlibMessageRepository(
            client,
            backgroundScope,
            SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
        ).also { runCurrent() }
    }

    /** The messages as they are now, once [held] lets them go. */
    private suspend fun page(
        fromMessageId: Long,
        offset: Int,
        limit: Int,
        topic: TdApi.MessageTopic?,
    ): TdResult<TdApi.Messages> {
        val from = if (fromMessageId == 0L) Long.MAX_VALUE else fromMessageId
        val newer = ids.filter { it > from }.take(-offset)
        val older = ids.filter { it <= from }.takeLast(limit + offset)
        held.await()
        return TdResult.Success(messages(*(older + newer).sortedDescending().map { inTopic(it, topic) }.toTypedArray()))
    }

    private fun inTopic(
        id: Long,
        topic: TdApi.MessageTopic?,
    ) = message(id = id, chatId = CHAT).apply { topicId = topic }

    /** The chat has no last message, as TDLib says it before anything else. */
    private suspend fun losesLastMessage() = client.emit(TdApi.UpdateChatLastMessage(CHAT, null, emptyArray()))

    /** The chat got messages up to [newest], more than TDLib catches up on: it sends the newest one only. */
    private suspend fun TestScope.missesMessages(
        newest: Long = MISSED_UP_TO,
        topic: TdApi.MessageTopic? = null,
    ) {
        ids = ids + ((ids.lastOrNull() ?: 0) + 1..newest)
        losesLastMessage()
        client.emit(updateNewMessage(inTopic(newest, topic)))
        client.emit(TdApi.UpdateChatLastMessage(CHAT, inTopic(newest, topic), emptyArray()))
        runCurrent()
    }

    private suspend fun TdlibMessageRepository.snapshot(topic: MessageTopic? = null): ChatHistory =
        history(CHAT, topic).first()

    private fun ChatHistory.ids() = messages.map { it.id }

    /** Newer pages lead from message [NEWEST], without a gap, to the chat's newest message. */
    private suspend fun assertPagesReachTheEnd(
        repository: TdlibMessageRepository,
        topic: MessageTopic? = null,
    ) {
        assertEquals(NEWEST, repository.snapshot(topic).ids().first())
        assertFalse(repository.snapshot(topic).reachedEnd)
        var pages = 0
        while (!repository.snapshot(topic).reachedEnd && pages < MOST_PAGES) {
            assertEquals(Outcome.Success(Unit), repository.loadNewer(CHAT, topic))
            pages++
        }
        val loaded = repository.snapshot(topic).ids()
        assertEquals(ids.last(), loaded.first())
        assertEquals((loaded.first() downTo loaded.last()).toList(), loaded)
    }

    @Test
    fun `a group shows no message under ones from long before, and newer pages bring those between`() =
        runTest {
            val repository = repository()
            repository.loadNewest(CHAT)

            missesMessages()

            assertPagesReachTheEnd(repository)
        }

    @Test
    fun `a forum topic of the group does the same`() =
        runTest {
            val repository = repository()
            val topic = MessageTopic.Forum(TOPIC)
            repository.loadNewest(CHAT, topic)

            missesMessages(topic = TdApi.MessageTopicForum(TOPIC))

            assertPagesReachTheEnd(repository, topic)
        }

    @Test
    fun `a post's comments do the same`() =
        runTest {
            val repository = repository()
            val thread = MessageTopic.Thread(THREAD)
            repository.loadNewest(CHAT, thread)

            missesMessages(topic = TdApi.MessageTopicThread(THREAD))

            assertPagesReachTheEnd(repository, thread)
        }

    @Test
    fun `once the end is reached again, new messages join`() =
        runTest {
            val repository = repository()
            repository.loadNewest(CHAT)
            missesMessages(newest = NEWEST + 20)
            repository.loadNewer(CHAT)
            assertTrue(repository.snapshot().reachedEnd)

            client.emit(updateNewMessage(message(id = NEWEST + 21, chatId = CHAT)))
            runCurrent()

            assertEquals(NEWEST + 21, repository.snapshot().ids().first())
        }

    @Test
    fun `messages missed while the newest page loads are missing from it too`() =
        runTest {
            val repository = repository()
            held = CompletableDeferred()
            val opening = async { repository.loadNewest(CHAT) }
            runCurrent()

            missesMessages()
            held.complete(Unit)
            opening.await()

            assertPagesReachTheEnd(repository)
        }

    @Test
    fun `the first message of a chat known to be empty is not taken for its first one ever`() =
        runTest {
            ids = emptyList()
            val repository = repository()
            repository.loadNewest(CHAT)
            assertTrue(repository.snapshot().reachedStart)

            missesMessages()
            assertEquals(emptyList<Long>(), repository.snapshot().ids())
            assertFalse(repository.snapshot().reachedStart)

            repository.loadNewest(CHAT)
            assertEquals(MISSED_UP_TO, repository.snapshot().ids().first())
            assertFalse(repository.snapshot().reachedStart)
        }

    @Test
    fun `the last message deleted, an empty page finds the end again`() =
        runTest {
            val repository = repository()
            repository.loadNewest(CHAT)
            ids = ids - NEWEST

            losesLastMessage()
            client.emit(updateDeleteMessages(CHAT, NEWEST))
            runCurrent()
            assertEquals(NEWEST - 1, repository.snapshot().ids().first())
            repository.loadNewer(CHAT)

            assertTrue(repository.snapshot().reachedEnd)
            assertEquals(NEWEST - 1, repository.snapshot().ids().first())
        }

    @Test
    fun `a cleared history shows as an empty chat at once, which the next message starts`() =
        runTest {
            ids = (1L..10L).toList()
            val repository = repository()
            repository.loadNewest(CHAT)
            repository.loadOlder(CHAT)
            assertTrue(repository.snapshot().reachedStart)
            val requests = client.sent.size

            losesLastMessage()
            client.emit(updateDeleteMessages(CHAT, *ids.toLongArray()))
            runCurrent()
            assertEquals(emptyList<Long>(), repository.snapshot().ids())
            assertTrue(repository.snapshot().reachedStart && repository.snapshot().reachedEnd)

            client.emit(updateNewMessage(message(id = 11, chatId = CHAT)))
            runCurrent()
            assertEquals(listOf(11L), repository.snapshot().ids())
            assertEquals(requests, client.sent.size)
        }

    @Test
    fun `old messages deleted after others were missed leave no empty chat`() =
        runTest {
            // As in a group that deletes its messages after a day: the loaded ones go, the missed ones are there.
            ids = (1L..10L).toList()
            val repository = repository()
            val topic = MessageTopic.Forum(TOPIC)
            for (shown in listOf(null, topic)) {
                repository.loadNewest(CHAT, shown)
                repository.loadOlder(CHAT, shown)
                assertTrue(repository.snapshot(shown).reachedStart)
            }
            // The newest one is in another topic, whose history does not see it.
            missesMessages(topic = TdApi.MessageTopicForum(OTHER_TOPIC))

            client.emit(updateDeleteMessages(CHAT, *(1L..10L).toList().toLongArray()))
            runCurrent()

            for (shown in listOf(null, topic)) {
                assertEquals(emptyList<Long>(), repository.snapshot(shown).ids())
                assertFalse(repository.snapshot(shown).reachedStart)
                repository.loadNewest(CHAT, shown)
                assertEquals(MISSED_UP_TO, repository.snapshot(shown).ids().first())
            }
        }

    private companion object {
        const val CHAT = 1L
        const val TOPIC = 5
        const val OTHER_TOPIC = 6
        const val THREAD = 40L
        const val NEWEST = 100L
        const val MISSED_UP_TO = 320L
        const val MOST_PAGES = 10
    }
}
