package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.ForumReads
import dev.kyralabs.pingogram.core.data.repository.SecretChatLinkPreviews
import dev.kyralabs.pingogram.core.data.repository.TdlibForumTopicRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageRepository
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.repository.ForumTopicRepository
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [ChatViewModel] on the app's repositories opening a group or a forum topic while the server answers nothing, as on a
 * proxy that lets the connection stand: it loads for as long as its requests may take, 30 seconds each, then says that
 * the messages could not be loaded, and "Try again" loads them once the server answers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatOpeningTimeoutTest : ChatViewModelHarness() {
    private val client = FakeTdlibClient()
    private var answers = false

    /** How long the first answer about a topic takes, the only one that comes; null for none. */
    private var topicFoundAfter: Duration? = null

    private suspend fun <T : TdApi.Object> answer(value: () -> T): TdResult<T> =
        if (answers) TdResult.Success(value()) else awaitCancellation()

    private fun page(vararg ids: Long) =
        TdApiFixtures.messages(
            *ids
                .map { TdApiFixtures.message(id = it, chatId = FORUM_CHAT).apply { topicId = topic } }
                .toTypedArray(),
        )

    private var topic: TdApi.MessageTopic? = null

    private fun TestScope.opened(topicId: MessageTopic.Forum? = null): ChatViewModel {
        topic = topicId?.let { TdApi.MessageTopicForum(it.topicId) }
        client.on(TdApi.GetChat::class) {
            TdResult.Success(TdApiFixtures.chat(id = it.chatId, lastMessage = TdApiFixtures.message(NEWEST)))
        }
        // TDLib has nothing locally, which it says at once.
        client.on(TdApi.GetChatHistory::class) {
            if (it.onlyLocal) TdResult.Success(page()) else answer { page(NEWEST, NEWEST - 1) }
        }
        client.on(TdApi.GetForumTopicHistory::class) { answer { page(NEWEST, NEWEST - 1) } }
        client.on(TdApi.GetForumTopic::class) {
            val time = topicFoundAfter
            topicFoundAfter = null
            if (time == null) answer { tdTopic() } else TdResult.Success(tdTopic()).also { delay(time) }
        }
        val messages =
            TdlibMessageRepository(
                client = client,
                scope = backgroundScope,
                linkPreviews = SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
            )
        val realTopics: ForumTopicRepository =
            TdlibForumTopicRepository(client, backgroundScope, ForumReads(client, chats, backgroundScope))
        runCurrent()
        val isKnown = topicId?.topicId == KNOWN_TOPIC
        return viewModel(
            chatId = FORUM_CHAT,
            topic = topicId,
            repository = messages,
            topics = if (isKnown) forumTopics else realTopics,
        ).also { send(it, ChatEvent.Started) }
    }

    private fun tdTopic(): TdApi.ForumTopic =
        TdApi.ForumTopic().apply {
            info =
                TdApi.ForumTopicInfo().apply {
                    chatId = FORUM_CHAT
                    forumTopicId = UNKNOWN_TOPIC
                    name = "Topic"
                    icon = TdApi.ForumTopicIcon(0, 0)
                }
            lastMessage = TdApiFixtures.message(id = NEWEST, chatId = FORUM_CHAT)
            lastReadInboxMessageId = NEWEST - 1
            unreadCount = 1
        }

    private fun TestScope.after(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    /** Loading for [time], then the error page, whose "Try again" loads the messages. */
    private fun TestScope.assertEndsInError(
        viewModel: ChatViewModel,
        time: Duration,
    ) {
        after(time - 1.seconds)
        assertEquals(ChatContent.Loading, viewModel.state.content)
        after(2.seconds)
        assertEquals(ChatContent.Error(DomainError.Network), viewModel.state.content)

        answers = true
        send(viewModel, ChatEvent.Retry)
        assertEquals(listOf(NEWEST, NEWEST - 1), viewModel.bubbles.map { it.id })
    }

    @Test
    fun `a group, after its history's 30 seconds`() =
        runViewModelTest {
            chats.setChats(chat(id = FORUM_CHAT, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false)))

            assertEndsInError(opened(), 30.seconds)
        }

    @Test
    fun `a topic opened at the newest message, after its history's 30 seconds`() =
        runViewModelTest {
            chats.setChats(forumChat)
            forumTopics.setTopics(FORUM_CHAT, forumTopic(KNOWN_TOPIC, lastReadInboxMessageId = NEWEST))

            assertEndsInError(opened(MessageTopic.Forum(KNOWN_TOPIC)), 30.seconds)
        }

    @Test
    fun `a topic opened at the unread messages, after the topic's 30 seconds and its history's`() =
        runViewModelTest {
            chats.setChats(forumChat)
            val topic = forumTopic(KNOWN_TOPIC, lastMessage = message(NEWEST, chatId = FORUM_CHAT))
            val unread = topic.copy(unreadCount = 1, lastReadInboxMessageId = NEWEST - 1)
            forumTopics.setTopics(FORUM_CHAT, unread)

            assertEndsInError(opened(MessageTopic.Forum(KNOWN_TOPIC)), 60.seconds)
        }

    @Test
    fun `a topic the app does not know yet, found at the last moment, after the 60 seconds that follow`() =
        runViewModelTest {
            chats.setChats(forumChat)
            topicFoundAfter = 29.seconds

            assertEndsInError(opened(MessageTopic.Forum(UNKNOWN_TOPIC)), 89.seconds)
        }

    private companion object {
        const val NEWEST = 400L
        const val KNOWN_TOPIC = 5
        const val UNKNOWN_TOPIC = 6
    }
}
