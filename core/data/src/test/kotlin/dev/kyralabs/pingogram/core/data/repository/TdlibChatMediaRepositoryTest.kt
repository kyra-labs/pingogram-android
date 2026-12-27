package dev.kyralabs.pingogram.core.data.repository

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatMediaFilter
import dev.kyralabs.pingogram.core.domain.model.ChatMediaPage
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.document
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageDocument
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messagePhoto
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageText
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageVideo
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.thumbnail
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateDeleteMessages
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

class TdlibChatMediaRepositoryTest {
    private val client = FakeTdlibClient()

    /** The repository under test: one per test, made in the test's scope. */
    private var made: TdlibChatMediaRepository? = null

    private fun TestScope.repository() = made ?: TdlibChatMediaRepository(client, backgroundScope).also { made = it }

    /** The chat's messages by id, which getMessage answers with; 404 for any other id, as for a deleted message. */
    private val messages = mutableMapOf<Long, TdApi.Message>()

    init {
        client.on(TdApi.GetMessage::class) { request ->
            messages[request.messageId]?.let { TdResult.Success(it) } ?: TdResult.Failure(TdError(404, "Not Found"))
        }
    }

    /**
     * Photos and videos with [photoIds] (every third one a video) and GIFs with [gifIds] in [CHAT], which
     * searchChatMessages finds as TDLib does: from from_message_id (included; 0 for the newest) on towards older
     * messages, shifted by the offset towards newer ones, at most limit messages, newest first. [totalCount] is what
     * TDLib counts, -1 if unknown.
     */
    private fun serveMedia(
        photoIds: List<Long>,
        gifIds: List<Long> = emptyList(),
        totalCount: Int? = null,
    ) {
        photoIds.forEachIndexed { index, id -> add(id, if (index % 3 == 2) messageVideo() else messagePhoto()) }
        gifIds.forEach { id -> add(id, messageAnimation()) }
        client.on(TdApi.SearchChatMessages::class) { request ->
            val isGifs = request.filter is TdApi.SearchMessagesFilterAnimation
            val ids = (if (isGifs) gifIds else photoIds).sortedDescending()
            val start = ids.indexOfFirst { request.fromMessageId == 0L || it <= request.fromMessageId }
            val first = (if (start < 0) ids.size else start) + request.offset
            val page = ids.subList(first.coerceIn(0, ids.size), (first + request.limit).coerceIn(0, ids.size))
            val found = page.map { messages.getValue(it) }.toTypedArray()
            TdResult.Success(TdApi.FoundChatMessages(totalCount ?: ids.size, found, page.lastOrNull() ?: 0))
        }
    }

    private fun add(
        id: Long,
        content: TdApi.MessageContent,
    ) {
        messages[id] = message(id = id, chatId = CHAT, content = content)
    }

    /** The repository with a conversation of [CHAT] shown, which loaded the messages [ids] of [messages]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun TestScope.repositoryShowing(vararg ids: Long): TdlibChatMediaRepository {
        val loaded = ids.sortedArrayDescending().map(messages::getValue).toTypedArray()
        client.on(TdApi.GetChatHistory::class, TdResult.Success(TdApi.Messages(loaded.size, loaded)))
        val previews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository())
        val history = TdlibMessageRepository(client, backgroundScope, previews)
        backgroundScope.launch { history.history(CHAT).collect {} }
        runCurrent()
        history.loadOlder(CHAT)
        return TdlibChatMediaRepository(client, backgroundScope, history)
    }

    private fun search() = client.sentOf<TdApi.SearchChatMessages>().single()

    private fun ChatMediaPage.ids() = messages.map { it.id }

    private fun Outcome<ChatMediaPage>.page() = (this as Outcome.Success).value

    // Opened

    @Test
    fun `a photo a shown conversation holds opens at once at the end its history reaches, without asking TDLib`() =
        runTest {
            add(7, messagePhoto())

            val page = repositoryShowing(7).knownOpened(CHAT, 7)

            assertEquals(listOf(7L), page?.ids())
            assertEquals(ChatMediaFilter.PhotosAndVideos, page?.filter)
            // The shown history goes up to the chat's newest message, and holds no newer media.
            assertEquals(true, page?.reachedNewest)
            assertEquals(emptyList<TdApi.GetMessage>(), client.sentOf<TdApi.GetMessage>())
        }

    @Test
    fun `nothing opens at once from a message no conversation shows, or that is not media`() =
        runTest {
            add(7, messagePhoto())
            add(8, messageText())

            val repository = repositoryShowing(8)

            assertEquals(null, repository.knownOpened(CHAT, 7))
            assertEquals(null, repository.knownOpened(CHAT, 8))
            assertEquals(null, repository().knownOpened(CHAT, 8))
        }

    @Test
    fun `the opened photo is a page of itself alone, among the photos and videos, and nothing is searched`() =
        runTest {
            serveMedia(photoIds = (1L..100L).toList())

            val page = repository().opened(CHAT, 50).page()

            assertEquals(listOf(50L), page.ids())
            assertEquals(ChatMediaFilter.PhotosAndVideos, page.filter)
            assertFalse(page.reachedOldest)
            assertFalse(page.reachedNewest)
            assertEquals(null, page.totalCount)
            assertEquals(emptyList<TdApi.SearchChatMessages>(), client.sentOf<TdApi.SearchChatMessages>())
        }

    @Test
    fun `a video opens among the photos and videos too`() =
        runTest {
            serveMedia(photoIds = listOf(1, 2, 3))

            val page = repository().opened(CHAT, 3).page()

            assertTrue(page.messages.single().content is MessageContent.Video)
            assertEquals(ChatMediaFilter.PhotosAndVideos, page.filter)
        }

    @Test
    fun `a GIF opens among the chat's GIFs`() =
        runTest {
            serveMedia(photoIds = listOf(1, 2), gifIds = listOf(3, 5))

            val page = repository().opened(CHAT, 5).page()

            assertEquals(ChatMediaFilter.Gifs, page.filter)
            assertEquals(listOf(5L), page.ids())
        }

    @Test
    fun `a message the search does not find opens all the same`() =
        runTest {
            serveMedia(photoIds = listOf(1, 2, 4))
            // Not among the photos TDLib's search knows, e.g. one being sent.
            add(3, messagePhoto())

            assertEquals(listOf(3L), repository().opened(CHAT, 3).page().ids())
        }

    @Test
    fun `a deleted message is not found`() =
        runTest {
            serveMedia(photoIds = listOf(1, 2))

            assertEquals(Outcome.Failure(DomainError.NotFound), repository().opened(CHAT, 7))
        }

    @Test
    fun `a message that is not media is not found`() =
        runTest {
            serveMedia(photoIds = listOf(1))
            add(2, messageText())

            assertEquals(Outcome.Failure(DomainError.NotFound), repository().opened(CHAT, 2))
        }

    @Test
    fun `a picture sent as a file opens as a page of its own, both ends reached`() =
        runTest {
            serveMedia(photoIds = listOf(1))
            add(2, messageDocument(document(fileName = "photo.jpg", mimeType = "image/jpeg", thumbnail = thumbnail())))

            val page = repository().opened(CHAT, 2).page()

            assertEquals(listOf(2L), page.ids())
            assertTrue(page.reachedOldest && page.reachedNewest)
            assertEquals(1, page.totalCount)
        }

    @Test
    fun `a picture sent as a file without a thumbnail opens as a page of its own`() =
        runTest {
            serveMedia(photoIds = listOf(1))
            add(2, messageDocument(document(fileName = "long.png", mimeType = "image/png", thumbnail = null)))

            val page = repository().opened(CHAT, 2).page()

            assertEquals(listOf(2L), page.ids())
            assertTrue(page.reachedOldest && page.reachedNewest)
            assertEquals(1, page.totalCount)
        }

    @Test
    fun `another file is not found`() =
        runTest {
            serveMedia(photoIds = listOf(1))
            add(2, messageDocument())

            assertEquals(Outcome.Failure(DomainError.NotFound), repository().opened(CHAT, 2))
        }

    @Test
    fun `self-destructing media is not among the chat's media`() =
        runTest {
            serveMedia(photoIds = listOf(1))
            add(2, messagePhoto(isSecret = true))

            assertEquals(Outcome.Failure(DomainError.NotFound), repository().opened(CHAT, 2))
        }

    // Older and newer

    @Test
    fun `the older page is the media just before the message, without it`() =
        runTest {
            serveMedia(photoIds = (1L..100L).toList())

            val page = repository().older(CHAT, ChatMediaFilter.PhotosAndVideos, 61).page()

            val request = search()
            assertEquals(listOf<Any>(61L, 0, 40), listOf(request.fromMessageId, request.offset, request.limit))
            assertEquals((60L downTo 22L).toList(), page.ids())
            assertFalse(page.reachedOldest)
            assertFalse(page.reachedNewest)
        }

    @Test
    fun `an older page with nothing before the message reaches the oldest end`() =
        runTest {
            serveMedia(photoIds = listOf(5, 6))

            val page = repository().older(CHAT, ChatMediaFilter.PhotosAndVideos, 5).page()

            assertEquals(emptyList<Long>(), page.ids())
            assertTrue(page.reachedOldest)
        }

    @Test
    fun `the newer page is the media just after the message, without it`() =
        runTest {
            serveMedia(photoIds = (1L..100L).toList())

            val page = repository().newer(CHAT, ChatMediaFilter.PhotosAndVideos, 30).page()

            val request = search()
            assertEquals(listOf<Any>(30L, -40, 41), listOf(request.fromMessageId, request.offset, request.limit))
            assertEquals((70L downTo 31L).toList(), page.ids())
            assertFalse(page.reachedNewest)
            assertFalse(page.reachedOldest)
        }

    @Test
    fun `a newer page with nothing after the message reaches the newest end`() =
        runTest {
            serveMedia(photoIds = listOf(5, 6))

            val page = repository().newer(CHAT, ChatMediaFilter.PhotosAndVideos, 6).page()

            assertEquals(emptyList<Long>(), page.ids())
            assertTrue(page.reachedNewest)
        }

    @Test
    fun `GIF pages search the GIFs`() =
        runTest {
            serveMedia(photoIds = listOf(1), gifIds = listOf(2, 3, 4))

            val page = repository().newer(CHAT, ChatMediaFilter.Gifs, 2).page()

            assertTrue(search().filter is TdApi.SearchMessagesFilterAnimation)
            assertEquals(listOf(4L, 3L), page.ids())
        }

    @Test
    fun `a page fails as the search fails`() =
        runTest {
            client.on(TdApi.SearchChatMessages::class, TdResult.Failure(TdError(400, "Chat not found")))

            assertEquals(
                Outcome.Failure(DomainError.NotFound),
                repository().older(CHAT, ChatMediaFilter.PhotosAndVideos, 5),
            )
        }

    @Test
    fun `an unknown total is null`() =
        runTest {
            serveMedia(photoIds = listOf(1, 2), totalCount = -1)

            assertEquals(null, repository().older(CHAT, ChatMediaFilter.PhotosAndVideos, 2).page().totalCount)
        }

    @Test
    fun `media of another kind in the results is left out`() =
        runTest {
            serveMedia(photoIds = listOf(1, 2, 3))
            add(2, messageText())

            assertEquals(listOf(1L), repository().older(CHAT, ChatMediaFilter.PhotosAndVideos, 3).page().ids())
        }

    // Position

    @Test
    fun `the position is TDLib's among the media of the filter`() =
        runTest {
            client.on(TdApi.GetChatMessagePosition::class, TdResult.Success(TdApi.Count(7)))

            val position = repository().position(CHAT, ChatMediaFilter.Gifs, 42)

            val request = client.sentOf<TdApi.GetChatMessagePosition>().single()
            assertEquals(Outcome.Success(7), position)
            assertEquals(listOf<Any?>(CHAT, null, 42L), listOf(request.chatId, request.topicId, request.messageId))
            assertTrue(request.filter is TdApi.SearchMessagesFilterAnimation)
        }

    @Test
    fun `the position fails where TDLib cannot tell it`() =
        runTest {
            client.on(
                TdApi.GetChatMessagePosition::class,
                TdResult.Failure(TdError(400, "Message can't be found in the filter")),
            )

            val position = repository().position(CHAT, ChatMediaFilter.PhotosAndVideos, 42)

            assertTrue(position is Outcome.Failure)
        }

    // Saving

    @Test
    fun `a message can be saved as its properties say`() =
        runTest {
            client.on(TdApi.GetMessageProperties::class) { request ->
                TdResult.Success(TdApi.MessageProperties().apply { canBeSaved = request.messageId == 42L })
            }

            assertEquals(Outcome.Success(true), repository().canBeSaved(CHAT, 42))
            assertEquals(Outcome.Success(false), repository().canBeSaved(CHAT, 43))
            val request = client.sentOf<TdApi.GetMessageProperties>().first()
            assertEquals(listOf(CHAT, 42L), listOf(request.chatId, request.messageId))
        }

    @Test
    fun `whether a message can be saved fails as its properties fail`() =
        runTest {
            client.on(TdApi.GetMessageProperties::class, TdResult.Failure(TdError(404, "Not Found")))

            assertEquals(Outcome.Failure(DomainError.NotFound), repository().canBeSaved(CHAT, 42))
        }

    // Deletions

    @Test
    fun `deleted messages of the chat come in batches, only those deleted for good`() =
        runTest {
            repository().deletedMessages(CHAT).test {
                client.emit(updateDeleteMessages(CHAT, 1, 2))
                client.emit(updateDeleteMessages(OTHER_CHAT, 3))
                client.emit(updateDeleteMessages(CHAT, 4, isPermanent = false, fromCache = true))
                client.emit(updateDeleteMessages(CHAT, 5))

                assertEquals(setOf(1L, 2L), awaitItem())
                assertEquals(setOf(5L), awaitItem())
            }
        }

    private companion object {
        const val CHAT = 100L
        const val OTHER_CHAT = 200L
    }
}

/** A GIF message's content. */
private fun messageAnimation() =
    TdApi.MessageAnimation(TdApiFixtures.animation(), TdApiFixtures.formattedText(""), false, false, false)
