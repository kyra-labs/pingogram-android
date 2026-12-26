package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.repository.SecretChatLinkPreviews
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageRepository
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.FORUM_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.SUPERGROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.forumChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.forumTopic
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * [ChatViewModel] on the app's [TdlibMessageRepository] when it has no messages to show: an opening brought none, or
 * TDLib unloaded them a minute after the chat was closed, its screen out of sight. Back on screen, the conversation
 * still shows them, loads them again where the user was, and follows the chat as before.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatHistoryDroppedTest : ChatViewModelHarness() {
    private val client = FakeTdlibClient()

    /** The chat's messages on Telegram. */
    private var ids = (1L..NEWEST).toList()

    /** Completes a page that waits, as on a slow connection; null while pages come at once. */
    private var slow: CompletableDeferred<Unit>? = null

    /** Why the next pages fail; null while they do not. */
    private var failure: TdError? = null

    private fun TestScope.repository() =
        TdlibMessageRepository(
            client = client,
            scope = backgroundScope,
            linkPreviews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
        ).also { runCurrent() }

    /** Answers as TDLib does for a chat with messages [ids], all of them in [topic] if not null. */
    private fun serve(topic: TdApi.MessageTopic? = null) {
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = it.chatId, lastMessage = tdMessage(ids.last(), it.chatId, topic)))
        }
        client.on(TdApi.GetChatHistory::class) { page(it.chatId, it.fromMessageId, it.offset, it.limit, topic) }
        client.on(TdApi.GetForumTopicHistory::class) { page(it.chatId, it.fromMessageId, it.offset, it.limit, topic) }
        client.on(TdApi.GetMessageThreadHistory::class) {
            page(it.chatId, it.fromMessageId, it.offset, it.limit, topic)
        }
        client.on(TdApi.GetForumTopic::class) {
            val last = tdMessage(ids.last(), it.chatId, topic)
            TdResult.Success(TdApi.ForumTopic().apply { lastMessage = last })
        }
        client.on(TdApi.GetMessageThread::class) {
            val replies = TdApi.MessageReplyInfo().apply { lastMessageId = ids.last() }
            TdResult.Success(TdApi.MessageThreadInfo().apply { replyInfo = replies })
        }
    }

    private suspend fun page(
        chatId: Long,
        fromMessageId: Long,
        offset: Int,
        limit: Int,
        topic: TdApi.MessageTopic?,
    ): TdResult<TdApi.Messages> {
        slow?.await()
        failure?.let { return TdResult.Failure(it) }
        val from = if (fromMessageId == 0L) Long.MAX_VALUE else fromMessageId
        val newer = ids.filter { it > from }.take(-offset)
        val older = ids.filter { it <= from }.takeLast(limit + offset)
        val page = (newer + older).sortedDescending().map { tdMessage(it, chatId, topic) }
        return TdResult.Success(TdApiFixtures.messages(*page.toTypedArray()))
    }

    private fun tdMessage(
        id: Long,
        chatId: Long,
        topic: TdApi.MessageTopic?,
    ) = TdApiFixtures.message(id = id, chatId = chatId).apply { topicId = topic }

    /** TDLib unloads the messages of the closed chat up to [newest]: by itself all but the chat's last one. */
    private suspend fun TestScope.unload(
        newest: Long = NEWEST - 1,
        chatId: Long = PRIVATE_CHAT,
    ) {
        val unloaded = ids.filter { it <= newest }.toLongArray()
        client.emit(TdApiFixtures.updateDeleteMessages(chatId, *unloaded, isPermanent = false, fromCache = true))
        runCurrent()
    }

    /** The chat opened at message [at] (null: its newest), its list showing messages [visible]. */
    private fun TestScope.opened(
        repository: TdlibMessageRepository,
        at: Long? = FAR_BACK,
        visible: LongRange = SHOWN,
    ): ChatViewModel {
        serve()
        chats.setChats(chat().copy(lastMessage = message(ids.last())))
        val viewModel = viewModel(messageId = at, repository = repository)
        send(viewModel, ChatEvent.Started, ChatEvent.MessagesVisible(visible.toSet()))
        return viewModel
    }

    private val ChatViewModel.messageIds get() = bubbles.map { it.id }

    /** Every content [viewModel]'s screen gets from now on, in order. */
    private fun TestScope.contentsOf(viewModel: ChatViewModel): List<ChatContent> {
        val contents = mutableListOf<ChatContent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { contents += it.content }
        }
        return contents
    }

    /**
     * Back on screen, [viewModel] never shows less than the messages the user saw, which stay where they are ([anchor]
     * as it was, so the list does not move), and follows the chat again: an edit of one of them shows.
     */
    private suspend fun TestScope.assertBackAt(
        viewModel: ChatViewModel,
        anchor: ListAnchor,
        visible: LongRange = SHOWN,
        chatId: Long = PRIVATE_CHAT,
    ) {
        val contents = contentsOf(viewModel)
        returnToScreen(viewModel)

        val shown = contents.map { it as? ChatContent.Content ?: error("Showed $it") }
        shown.forEach { content ->
            val ids = content.items.filterIsInstance<ChatItem.Bubble>().map { it.id }
            assertTrue(ids.containsAll(visible.toList()), "Showed $ids")
        }
        assertEquals(anchor, viewModel.anchor)

        client.emit(
            TdApiFixtures.updateMessageContent(chatId, visible.last, TdApiFixtures.messageText("Edited since")),
        )
        runCurrent()
        assertEquals("Edited since", viewModel.bubble(visible.last).text.text)
    }

    @Test
    fun `memory given back while the app was in the background, which leaves a conversation its messages`() =
        runViewModelTest {
            val repository = repository()
            val viewModel = opened(repository)
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            repository.trimMemory()

            assertBackAt(viewModel, anchor)
        }

    @Test
    fun `three other conversations opened over it, which leave it its messages`() =
        runViewModelTest {
            val repository = repository()
            val viewModel = opened(repository)
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            (1L..3L).forEach { repository.loadNewest(PRIVATE_CHAT + it) }

            assertBackAt(viewModel, anchor)
        }

    @Test
    fun `TDLib unloaded every message of a conversation that did not reach the newest one`() =
        runViewModelTest {
            val viewModel = opened(repository())
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            unload()

            assertBackAt(viewModel, anchor)
        }

    @Test
    fun `TDLib unloaded all but the newest message while the user read older ones`() =
        runViewModelTest {
            val viewModel = opened(repository(), at = null, visible = NEWEST - 30..NEWEST - 25)
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            unload()

            assertBackAt(viewModel, anchor, visible = NEWEST - 30..NEWEST - 25)
        }

    @Test
    fun `TDLib unloaded all but the newest message, which the user was at`() =
        runViewModelTest {
            val viewModel = opened(repository(), at = null, visible = NEWEST - 5..NEWEST)
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            unload()

            assertBackAt(viewModel, anchor, visible = NEWEST - 5..NEWEST)
        }

    @Test
    fun `a conversation that jumped before still follows the chat`() =
        runViewModelTest {
            val viewModel = opened(repository(), at = null, visible = NEWEST - 5..NEWEST)
            send(viewModel, ChatEvent.OpenReply(FAR_BACK), ChatEvent.MessagesVisible(SHOWN.toSet()))
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            unload()

            assertBackAt(viewModel, anchor)
        }

    @Test
    fun `the messages stay on screen for as long as they load again`() =
        runViewModelTest {
            val viewModel = opened(repository())
            val before = viewModel.messageIds
            leaveScreen(viewModel)
            unload()
            slow = CompletableDeferred()

            returnToScreen(viewModel)
            assertEquals(before, viewModel.messageIds)

            slow?.complete(Unit)
            runCurrent()
            assertTrue(viewModel.messageIds.containsAll(SHOWN.toList()))
        }

    @Test
    fun `messages that came meanwhile are there`() =
        runViewModelTest {
            val viewModel = opened(repository(), at = null, visible = NEWEST - 5..NEWEST)
            leaveScreen(viewModel)
            unload()
            (NEWEST + 1..NEWEST + 3).forEach { new ->
                ids = ids + new
                client.emit(TdApi.UpdateNewMessage(tdMessage(new, PRIVATE_CHAT, topic = null)))
            }

            returnToScreen(viewModel)

            assertEquals(NEWEST + 3, viewModel.messageIds.first())
            assertTrue(viewModel.messageIds.containsAll((NEWEST - 5..NEWEST).toList()))
            assertTrue(viewModel.content.reachedEnd)
        }

    @Test
    fun `the message the user was at was deleted meanwhile`() =
        runViewModelTest {
            val viewModel = opened(repository())
            val before = viewModel.anchor
            leaveScreen(viewModel)
            unload()
            ids = ids - SHOWN.last

            returnToScreen(viewModel)

            assertTrue(viewModel.messageIds.containsAll(SHOWN.toList() - SHOWN.last))
            assertEquals(AnchorTarget.Message(SHOWN.last, highlight = false, atBottom = true), viewModel.anchor.target)
            assertTrue(viewModel.anchor.id > before.id)
        }

    @Test
    fun `the newest message, which the user was at, was sent meanwhile and has another id`() =
        runViewModelTest {
            val viewModel = opened(repository(), at = null, visible = NEWEST - 5..NEWEST)
            val anchor = viewModel.anchor
            leaveScreen(viewModel)
            unload()
            ids = ids - NEWEST + (NEWEST + 1)
            client.emit(TdApi.UpdateMessageSendSucceeded(tdMessage(NEWEST + 1, PRIVATE_CHAT, topic = null), NEWEST))

            returnToScreen(viewModel)

            assertEquals(NEWEST + 1, viewModel.messageIds.first())
            assertEquals(anchor, viewModel.anchor)
        }

    @Test
    fun `every message was deleted meanwhile`() =
        runViewModelTest {
            val viewModel = opened(repository())
            leaveScreen(viewModel)
            unload()
            ids = emptyList()
            client.on(TdApi.GetChat::class) { TdResult.Success(TdApiFixtures.chat(id = it.chatId)) }

            returnToScreen(viewModel)

            assertEquals(ChatContent.Empty, viewModel.state.content)
        }

    @Test
    fun `a page that fails leaves the messages on screen, and Try again loads them`() =
        runViewModelTest {
            val viewModel = opened(repository())
            val before = viewModel.messageIds
            leaveScreen(viewModel)
            unload()
            failure = TdError(FAILED, "SOME_ERROR")

            returnToScreen(viewModel)
            assertEquals(before, viewModel.messageIds)
            assertTrue(viewModel.content.olderError != null && viewModel.content.newerError != null)

            failure = null
            send(viewModel, ChatEvent.Retry)
            assertTrue(viewModel.content.olderError == null && viewModel.content.newerError == null)
            assertTrue(viewModel.messageIds.containsAll(SHOWN.toList()))
            client.emit(
                TdApiFixtures.updateMessageContent(PRIVATE_CHAT, SHOWN.last, TdApiFixtures.messageText("Edited since")),
            )
            runCurrent()
            assertEquals("Edited since", viewModel.bubble(SHOWN.last).text.text)
        }

    @Test
    fun `left before its first page came, it opens on the way back`() =
        runViewModelTest {
            slow = CompletableDeferred()
            val viewModel = opened(repository(), visible = LongRange.EMPTY)
            leaveScreen(viewModel, after = 10.seconds)
            slow?.complete(Unit)
            runCurrent()
            unload()

            returnToScreen(viewModel)

            assertTrue(FAR_BACK in viewModel.messageIds)
            assertEquals(AnchorTarget.Message(FAR_BACK), viewModel.anchor.target)
        }

    @Test
    fun `every loaded message deleted at once, older ones load`() =
        runViewModelTest {
            val viewModel = opened(repository(), at = null, visible = NEWEST - 5..NEWEST)
            val loaded = viewModel.messageIds
            ids = ids - loaded.toSet()

            client.emit(TdApiFixtures.updateDeleteMessages(PRIVATE_CHAT, *loaded.toLongArray()))
            runCurrent()

            assertEquals(ids.last(), viewModel.messageIds.first())
        }

    @Test
    fun `an opening that brought no messages loads again, in a group`() =
        runViewModelTest {
            val viewModel = openedGroup(AnswersNothing(repository(), times = 1))

            assertEquals(NEWEST, viewModel.messageIds.first())
        }

    @Test
    fun `an opening that brought no messages loads again, in a topic`() =
        runViewModelTest {
            val viewModel = openedTopic(AnswersNothing(repository(), times = 1))

            assertEquals(NEWEST, viewModel.messageIds.first())
        }

    @Test
    fun `an opening that never brings messages says so, and Try again loads them`() =
        runViewModelTest {
            val repository = AnswersNothing(repository(), times = Int.MAX_VALUE)
            val viewModel = openedGroup(repository)
            assertTrue(viewModel.state.content is ChatContent.Error, "Showed ${viewModel.state.content}")

            repository.times = 0
            send(viewModel, ChatEvent.Retry)

            assertEquals(NEWEST, viewModel.messageIds.first())
        }

    @Test
    fun `an opening that brought no messages hangs as it loads again, which Try again does not wait for`() =
        runViewModelTest {
            slow = CompletableDeferred()
            val viewModel = openedGroup(AnswersNothing(repository(), times = 1))
            advanceTimeBy(SlowAfter)
            runCurrent()
            assertEquals(ChatContent.Loading, viewModel.state.content)

            slow = null
            send(viewModel, ChatEvent.Retry)

            assertEquals(NEWEST, viewModel.messageIds.first())
        }

    /** A group opened at message [at] (null: its newest). */
    private fun TestScope.openedGroup(
        repository: MessageRepository,
        at: Long? = null,
    ): ChatViewModel {
        serve()
        val group = chat(id = FORUM_CHAT, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false))
        chats.setChats(group.copy(lastMessage = message(NEWEST, chatId = FORUM_CHAT)))
        return viewModel(FORUM_CHAT, messageId = at, repository = repository).also { send(it, ChatEvent.Started) }
    }

    /** A forum topic opened at message [at] (null: its newest). */
    private fun TestScope.openedTopic(
        repository: MessageRepository,
        at: Long? = null,
    ): ChatViewModel {
        serve(TdApi.MessageTopicForum(TOPIC))
        chats.setChats(forumChat)
        forumTopics.setTopics(
            FORUM_CHAT,
            forumTopic(TOPIC, lastMessage = message(NEWEST, chatId = FORUM_CHAT), lastReadInboxMessageId = NEWEST),
        )
        return viewModel(FORUM_CHAT, messageId = at, topic = MessageTopic.Forum(TOPIC), repository = repository)
            .also { send(it, ChatEvent.Started) }
    }

    @Test
    fun `nothing loads until the screen is back`() =
        runViewModelTest {
            val viewModel = opened(repository())
            leaveScreen(viewModel)
            val before = client.sentOf<TdApi.GetChatHistory>().size

            unload()
            advanceTimeBy(5.minutes)
            assertEquals(before, client.sentOf<TdApi.GetChatHistory>().size)

            returnToScreen(viewModel)
            assertTrue(client.sentOf<TdApi.GetChatHistory>().size > before)
        }

    @Test
    fun `a group`() =
        runViewModelTest {
            val viewModel = openedGroup(repository(), at = FAR_BACK)
            send(viewModel, ChatEvent.MessagesVisible(SHOWN.toSet()))
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            unload(chatId = FORUM_CHAT)

            assertBackAt(viewModel, anchor, chatId = FORUM_CHAT)
        }

    @Test
    fun `a forum topic`() =
        runViewModelTest {
            val viewModel = openedTopic(repository(), at = FAR_BACK)
            send(viewModel, ChatEvent.MessagesVisible(SHOWN.toSet()))
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            unload(chatId = FORUM_CHAT)

            assertBackAt(viewModel, anchor, chatId = FORUM_CHAT)
        }

    @Test
    fun `a post's comments, left where the post and the first comments show`() =
        runViewModelTest {
            val post = 1L
            serve(TdApi.MessageTopicThread(post))
            chats.setChats(chat(id = FORUM_CHAT, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false)))
            threads.threads[FORUM_CHAT to post] =
                MessageThread(
                    chatId = FORUM_CHAT,
                    threadId = post,
                    head = persistentListOf(message(post, chatId = FORUM_CHAT)),
                    replyCount = ids.size - 1,
                    unreadCount = 0,
                    lastReadInboxMessageId = NEWEST,
                    lastReadOutboxMessageId = 0,
                )
            val viewModel =
                viewModel(FORUM_CHAT, messageId = 3, topic = MessageTopic.Thread(post), repository = repository())
            send(viewModel, ChatEvent.Started, ChatEvent.NearOldestChanged(isNearOldest = true))
            send(viewModel, ChatEvent.MessagesVisible((1L..4L).toSet()))
            val anchor = viewModel.anchor
            leaveScreen(viewModel)

            unload(chatId = FORUM_CHAT)

            assertBackAt(viewModel, anchor, visible = 1L..4L, chatId = FORUM_CHAT)
        }

    /** [repository] whose first [times] openings succeed without a message, as when its window was gone by then. */
    private class AnswersNothing(
        private val repository: MessageRepository,
        var times: Int,
    ) : MessageRepository by repository {
        override suspend fun loadNewest(
            chatId: Long,
            topic: MessageTopic?,
        ): Outcome<Unit> = if (times-- > 0) Outcome.Success(Unit) else repository.loadNewest(chatId, topic)
    }

    private companion object {
        const val NEWEST = 400L
        const val FAR_BACK = 100L
        const val TOPIC = 5
        const val FAILED = 500

        /** The messages the list shows around [FAR_BACK]. */
        val SHOWN = 97L..102L
    }
}
