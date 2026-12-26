package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.ForumReads
import dev.kyralabs.pingogram.core.data.repository.SecretChatLinkPreviews
import dev.kyralabs.pingogram.core.data.repository.TdlibForumTopicRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageRepository
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.FORUM_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.SUPERGROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.forumChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.forumTopic
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/**
 * "Try again" while a conversation still loads ([ChatLoading] offers it after a while): whatever the server left
 * without an answer is asked for anew, nothing waits for the old request, and its late answer changes nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatLoadingRetryTest : ChatViewModelHarness() {
    private val client = FakeTdlibClient()

    /** The requests that reached the server, in order; each waits for its answer. */
    private val asked = mutableListOf<Request>()

    private class Request(
        val name: String,
        val answer: CompletableDeferred<Unit> = CompletableDeferred(),
    )

    private suspend fun ask(name: String) {
        val request = Request(name)
        asked += request
        request.answer.await()
    }

    private val names get() = asked.map { it.name }

    /** The server answers the last request, and the earlier ones never. */
    private fun TestScope.answerLast() {
        asked.last().answer.complete(Unit)
        runCurrent()
    }

    private fun page(topic: TdApi.MessageTopic? = null) =
        TdResult.Success(
            TdApiFixtures.messages(
                *longArrayOf(NEWEST, NEWEST - 1)
                    .map { TdApiFixtures.message(id = it, chatId = FORUM_CHAT).apply { topicId = topic } }
                    .toTypedArray(),
            ),
        )

    /** The conversation [topic] of the group, or all of it, on the app's own repositories. */
    private fun TestScope.opened(
        topic: MessageTopic? = null,
        knownTopic: Boolean = false,
    ): ChatViewModel {
        var isTopicFound = knownTopic
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = it.chatId, lastMessage = TdApiFixtures.message(NEWEST)))
        }
        client.on(TdApi.GetChatHistory::class) {
            if (it.onlyLocal) return@on TdResult.Success(TdApiFixtures.messages())
            ask("history")
            page()
        }
        client.on(TdApi.GetForumTopicHistory::class) {
            ask("history")
            page(TdApi.MessageTopicForum(it.forumTopicId))
        }
        client.on(TdApi.GetMessageThreadHistory::class) {
            ask("history")
            page(TdApi.MessageTopicThread(it.messageId))
        }
        client.on(TdApi.GetForumTopic::class) {
            // Once found, it only tells where the history ends, which is no part of these tests.
            if (!isTopicFound) ask("topic")
            isTopicFound = true
            TdResult.Success(tdTopic())
        }
        client.on(TdApi.GetMessageThread::class) {
            val replies = TdApi.MessageReplyInfo().apply { lastMessageId = NEWEST }
            TdResult.Success(TdApi.MessageThreadInfo().apply { replyInfo = replies })
        }
        val messages =
            TdlibMessageRepository(
                client = client,
                scope = backgroundScope,
                linkPreviews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
            )
        val realTopics = TdlibForumTopicRepository(client, backgroundScope, ForumReads(client, chats, backgroundScope))
        runCurrent()
        return viewModel(
            chatId = FORUM_CHAT,
            topic = topic,
            repository = messages,
            topics = if (knownTopic) forumTopics else realTopics,
        ).also { send(it, ChatEvent.Started) }
    }

    private fun tdTopic(): TdApi.ForumTopic =
        TdApi.ForumTopic().apply {
            info =
                TdApi.ForumTopicInfo().apply {
                    chatId = FORUM_CHAT
                    forumTopicId = TOPIC
                    name = "Topic"
                    icon = TdApi.ForumTopicIcon(0, 0)
                }
            lastMessage = TdApiFixtures.message(id = NEWEST, chatId = FORUM_CHAT)
            lastReadInboxMessageId = NEWEST
        }

    /** Nothing for as long as the conversation waits before it offers "Try again", then a tap on it. */
    private fun TestScope.retryAfterTheWait(viewModel: ChatViewModel) {
        advanceTimeBy(SlowAfter)
        runCurrent()
        assertEquals(ChatContent.Loading, viewModel.state.content)
        send(viewModel, ChatEvent.Retry)
    }

    private fun assertShows(viewModel: ChatViewModel) =
        assertEquals(listOf(NEWEST, NEWEST - 1), viewModel.bubbles.map { it.id })

    @Test
    fun `a group's history that hangs is asked for again, and shows with the new answer`() =
        runViewModelTest {
            chats.setChats(chat(id = FORUM_CHAT, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false)))
            val viewModel = opened()

            retryAfterTheWait(viewModel)
            assertEquals(listOf("history", "history"), names)
            assertEquals(ChatContent.Loading, viewModel.state.content)

            answerLast()
            assertShows(viewModel)
        }

    @Test
    fun `the old answer coming late changes nothing`() =
        runViewModelTest {
            chats.setChats(chat(id = FORUM_CHAT, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false)))
            val viewModel = opened()
            retryAfterTheWait(viewModel)
            answerLast()
            val shown = viewModel.state.content

            asked.first().answer.complete(Unit)
            runCurrent()

            assertEquals(shown, viewModel.state.content)
        }

    @Test
    fun `a topic's history that hangs is asked for again, the topic itself is not`() =
        runViewModelTest {
            chats.setChats(forumChat)
            forumTopics.setTopics(FORUM_CHAT, forumTopic(TOPIC, lastReadInboxMessageId = NEWEST))
            val viewModel = opened(MessageTopic.Forum(TOPIC), knownTopic = true)

            retryAfterTheWait(viewModel)
            assertEquals(listOf("history", "history"), names)

            answerLast()
            assertShows(viewModel)
        }

    @Test
    fun `a topic the app does not know is asked for again when that hangs`() =
        runViewModelTest {
            chats.setChats(forumChat)
            val viewModel = opened(MessageTopic.Forum(TOPIC))

            retryAfterTheWait(viewModel)
            assertEquals(listOf("topic", "topic"), names)

            answerLast()
            assertEquals("history", names.last())
            answerLast()
            assertShows(viewModel)
        }

    @Test
    fun `comments whose thread hangs are asked for again`() =
        runViewModelTest {
            chats.setChats(forumChat)
            threads.threads[FORUM_CHAT to THREAD] = thread()
            threads.beforeAnswer = { ask("thread") }
            val viewModel = opened(MessageTopic.Thread(THREAD))

            retryAfterTheWait(viewModel)
            assertEquals(listOf("thread", "thread"), names)

            answerLast()
            assertEquals("history", names.last())
            answerLast()
            assertShows(viewModel)
        }

    @Test
    fun `comments whose history hangs ask for it again, the thread itself is not`() =
        runViewModelTest {
            chats.setChats(forumChat)
            threads.threads[FORUM_CHAT to THREAD] = thread()
            val viewModel = opened(MessageTopic.Thread(THREAD))

            retryAfterTheWait(viewModel)

            assertEquals(listOf("history", "history"), names)
            assertEquals(1, threads.requests.size)
        }

    @Test
    fun `Try again on the error page shows the conversation loading`() =
        runViewModelTest {
            chats.setChats(chat(id = FORUM_CHAT, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false)))
            val viewModel = opened()
            advanceTimeBy(31.seconds)
            runCurrent()
            assertEquals(ChatContent.Error(DomainError.Network), viewModel.state.content)

            send(viewModel, ChatEvent.Retry)

            assertEquals(ChatContent.Loading, viewModel.state.content)
            answerLast()
            assertShows(viewModel)
        }

    private fun thread() =
        MessageThread(
            chatId = FORUM_CHAT,
            threadId = THREAD,
            head = persistentListOf(message(THREAD, chatId = FORUM_CHAT)),
            replyCount = 2,
            unreadCount = 0,
            lastReadInboxMessageId = NEWEST,
            lastReadOutboxMessageId = 0,
        )

    private companion object {
        const val NEWEST = 400L
        const val TOPIC = 6
        const val THREAD = 100L
    }
}
