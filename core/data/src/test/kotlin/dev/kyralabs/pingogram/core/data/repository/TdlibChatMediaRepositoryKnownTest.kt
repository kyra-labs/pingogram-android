package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.ChatMediaFilter
import dev.kyralabs.pingogram.core.domain.model.ChatMediaPage
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messagePhoto
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageText
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageVideo
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.pendingState
import dev.kyralabs.pingogram.core.testing.inTopic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [TdlibChatMediaRepository.knownOpened] with the history of the whole chat that a conversation holds, and
 * [TdlibChatMediaRepository.knownCount]. The history is a real [TdlibMessageRepository] on the fake client.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibChatMediaRepositoryKnownTest {
    private val client = FakeTdlibClient()

    /** The content of the chat's messages by id; a photo for any id not in it. */
    private val contents = mutableMapOf<Long, TdApi.MessageContent>()

    /** Ids of the messages being sent. */
    private val sending = mutableSetOf<Long>()

    private var chatIds: List<Long> = emptyList()

    /**
     * Answers getChatHistory as TDLib does for [CHAT] with messages [ids], all of them local: from from_message_id
     * (0: the newest) on, -offset newer ones and the rest from it back, up to the limit, newest first.
     */
    private fun serveChat(ids: LongRange) {
        chatIds = ids.toList()
        client.on(TdApi.GetChatHistory::class) { request ->
            val from = if (request.fromMessageId == 0L) Long.MAX_VALUE else request.fromMessageId
            val newer = chatIds.filter { it > from }.take(-request.offset)
            val older = chatIds.filter { it <= from }.takeLast(request.limit + request.offset)
            val page = (newer + older).sortedDescending().map(::sent).toTypedArray()
            TdResult.Success(messages(*page))
        }
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = CHAT, lastMessage = chatIds.lastOrNull()?.let(::sent)))
        }
    }

    private fun sent(id: Long) =
        message(
            id = id,
            chatId = CHAT,
            content = contents[id] ?: messagePhoto(),
            sendingState = if (id in sending) pendingState() else null,
        )

    private fun TestScope.shown(topic: MessageTopic? = null): TdlibMessageRepository {
        val previews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository())
        return TdlibMessageRepository(client, backgroundScope, previews).also { history ->
            backgroundScope.launch { history.history(CHAT, topic).collect {} }
            runCurrent()
        }
    }

    private fun TestScope.mediaOf(history: TdlibMessageRepository) =
        TdlibChatMediaRepository(client, backgroundScope, history)

    /** The newest messages, and the chat's start too where [toStart]: the history then reaches both its ends. */
    private suspend fun TestScope.repositoryShowing(toStart: Boolean = true): TdlibChatMediaRepository {
        val history = shown()
        history.loadOlder(CHAT)
        if (toStart) history.loadOlder(CHAT)
        return mediaOf(history)
    }

    /** A history around message [id] of a chat longer than it, which reaches neither of the chat's ends. */
    private suspend fun TestScope.repositoryShowingAround(id: Long): TdlibChatMediaRepository {
        val history = shown()
        history.loadAround(CHAT, id)
        return mediaOf(history)
    }

    private fun ChatMediaPage.ids() = messages.map { it.id }

    // Opened

    @Test
    fun `the page holds the photos and videos of the history around the opened one, newest first`() =
        runTest {
            serveChat(1L..6L)
            contents[2] = messageVideo()
            contents[5] = messageVideo()

            val page = repositoryShowing().knownOpened(CHAT, 4)

            assertEquals(listOf(6L, 5L, 4L, 3L, 2L, 1L), page?.ids())
            assertEquals(ChatMediaFilter.PhotosAndVideos, page?.filter)
            assertEquals(null, page?.totalCount)
        }

    @Test
    fun `other content of the history is left out of a page of photos and videos`() =
        runTest {
            serveChat(1L..6L)
            contents[2] = messageText()
            contents[5] = messageAnimation()

            val page = repositoryShowing().knownOpened(CHAT, 4)

            assertEquals(listOf(6L, 4L, 3L, 1L), page?.ids())
        }

    @Test
    fun `a GIF opens among the GIFs of the history only`() =
        runTest {
            serveChat(1L..6L)
            contents[2] = messageAnimation()
            contents[3] = messageText()
            contents[5] = messageAnimation()

            val page = repositoryShowing().knownOpened(CHAT, 2)

            assertEquals(listOf(5L, 2L), page?.ids())
            assertEquals(ChatMediaFilter.Gifs, page?.filter)
        }

    @Test
    fun `both ends are reached where the history reaches the chat's start and newest message`() =
        runTest {
            serveChat(1L..6L)

            val page = repositoryShowing().knownOpened(CHAT, 4)

            assertTrue(page?.reachedOldest ?: false)
            assertTrue(page?.reachedNewest ?: false)
        }

    @Test
    fun `no end is reached where the history reaches neither`() =
        runTest {
            serveChat(1L..200L)

            val page = repositoryShowingAround(100).knownOpened(CHAT, 100)

            assertTrue(page?.ids()?.containsAll(listOf(101L, 100L, 99L)) ?: false)
            assertFalse(page?.reachedOldest ?: true)
            assertFalse(page?.reachedNewest ?: true)
        }

    @Test
    fun `the oldest end is not reached while the history has not got to the chat's start`() =
        runTest {
            serveChat(1L..6L)

            val page = repositoryShowing(toStart = false).knownOpened(CHAT, 4)

            assertFalse(page?.reachedOldest ?: true)
            assertTrue(page?.reachedNewest ?: false)
        }

    @Test
    fun `at most ten media are kept on each side, and a side that was cut does not reach its end`() =
        runTest {
            serveChat(1L..30L)

            val page = repositoryShowing().knownOpened(CHAT, 15)

            assertEquals((25L downTo 5L).toList(), page?.ids())
            assertFalse(page?.reachedOldest ?: true)
            assertFalse(page?.reachedNewest ?: true)
        }

    @Test
    fun `a side with exactly ten media loses none and reaches its end`() =
        runTest {
            serveChat(1L..30L)

            val page = repositoryShowing().knownOpened(CHAT, 20)

            assertEquals((30L downTo 10L).toList(), page?.ids())
            assertFalse(page?.reachedOldest ?: true)
            assertTrue(page?.reachedNewest ?: false)
        }

    @Test
    fun `the cut side is the one with more than ten media, the other reaches its end`() =
        runTest {
            serveChat(1L..30L)

            val page = repositoryShowing().knownOpened(CHAT, 8)

            assertEquals((18L downTo 1L).toList(), page?.ids())
            assertTrue(page?.reachedOldest ?: false)
            assertFalse(page?.reachedNewest ?: true)
        }

    @Test
    fun `media being sent is left out of the page`() =
        runTest {
            serveChat(1L..6L)
            sending += 5L

            val page = repositoryShowing().knownOpened(CHAT, 4)

            assertEquals(listOf(6L, 4L, 3L, 2L, 1L), page?.ids())
        }

    @Test
    fun `an opened message that is being sent opens alone`() =
        runTest {
            serveChat(1L..6L)
            sending += 5L

            val page = repositoryShowing().knownOpened(CHAT, 5)

            assertEquals(listOf(5L), page?.ids())
            assertFalse(page?.reachedOldest ?: true)
            assertFalse(page?.reachedNewest ?: true)
        }

    @Test
    fun `a message only a topic's history holds opens alone`() =
        runTest {
            client.on(
                TdApi.GetForumTopicHistory::class,
                TdResult.Success(
                    messages(
                        sent(8).inTopic(TdApi.MessageTopicForum(TOPIC)),
                        sent(7).inTopic(TdApi.MessageTopicForum(TOPIC)),
                    ),
                ),
            )
            val history = shown(MessageTopic.Forum(TOPIC))
            history.loadOlder(CHAT, MessageTopic.Forum(TOPIC))

            val page = mediaOf(history).knownOpened(CHAT, 8)

            assertEquals(listOf(8L), page?.ids())
            assertFalse(page?.reachedOldest ?: true)
            assertFalse(page?.reachedNewest ?: true)
        }

    // Count

    @Test
    fun `the known count is what TDLib counts without the server`() =
        runTest {
            client.on(TdApi.GetChatMessageCount::class, TdResult.Success(TdApi.Count(14)))

            val count = mediaOf(shown()).knownCount(CHAT, ChatMediaFilter.Gifs)

            val request = client.sentOf<TdApi.GetChatMessageCount>().single()
            assertEquals(14, count)
            assertEquals(listOf<Any?>(CHAT, null, true), listOf(request.chatId, request.topicId, request.returnLocal))
            assertTrue(request.filter is TdApi.SearchMessagesFilterAnimation)
        }

    @Test
    fun `the known count of photos and videos asks for their filter`() =
        runTest {
            client.on(TdApi.GetChatMessageCount::class, TdResult.Success(TdApi.Count(3)))

            mediaOf(shown()).knownCount(CHAT, ChatMediaFilter.PhotosAndVideos)

            assertTrue(
                client.sentOf<TdApi.GetChatMessageCount>().single().filter is TdApi.SearchMessagesFilterPhotoAndVideo,
            )
        }

    @Test
    fun `an unknown count is null`() =
        runTest {
            client.on(TdApi.GetChatMessageCount::class, TdResult.Success(TdApi.Count(-1)))

            assertEquals(null, mediaOf(shown()).knownCount(CHAT, ChatMediaFilter.PhotosAndVideos))
        }

    @Test
    fun `a count that fails is null`() =
        runTest {
            client.on(TdApi.GetChatMessageCount::class, TdResult.Failure(TdError(400, "Chat not found")))

            assertEquals(null, mediaOf(shown()).knownCount(CHAT, ChatMediaFilter.PhotosAndVideos))
        }

    private companion object {
        const val CHAT = 100L
        const val TOPIC = 7
    }
}

/** A GIF message's content. */
private fun messageAnimation() =
    TdApi.MessageAnimation(TdApiFixtures.animation(), TdApiFixtures.formattedText(""), false, false, false)
