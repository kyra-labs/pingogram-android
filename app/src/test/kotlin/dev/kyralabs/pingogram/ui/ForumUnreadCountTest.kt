package dev.kyralabs.pingogram.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.inTopic
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import dev.kyralabs.pingogram.feature.chats.R as ChatsR

/**
 * A group with topics in the chat list once all its topics are read (issue 1587), on the real screens and repositories
 * over a [FakeTdlibClient] that counts as TDLib does ([ForumScript]): reading a topic changes the topic alone, and the
 * chat's own count, which the row, the folder tabs, the widgets and the notifications take, only follows a read of the
 * whole chat.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ForumUnreadCountTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    private val tdlib = FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
    private val script = ForumScript(tdlib)

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `a group whose last unread topic was read shows no unread count in the chat list`() {
        setApp()

        // On its title: the topics' names below it open their topic.
        composeRule.onNode(rowMatcher).performTouchInput { click(Offset(centerX, height * TITLE_LINE)) }
        await("the topic list") { exists(topicMatcher) }
        composeRule.onNode(topicMatcher).performClick()
        await("the topic to be read") { script.unreadInTopic == 0 }
        back()
        await("the topic list") { exists(topicMatcher) }
        back()

        await("the group's row") { exists(rowMatcher) }
        val isRead = runCatching { await("a row without unread messages") { !row().contains("unread") } }.isSuccess
        assertTrue("All topics are read, and the row says: ${row()}", isRead)
        assertEquals(0, script.unreadInChat)
    }

    @Test
    fun `opening the group without reading its topic keeps the count`() {
        setApp()

        composeRule.onNode(rowMatcher).performTouchInput { click(Offset(centerX, height * TITLE_LINE)) }
        await("the topic list") { exists(topicMatcher) }
        back()
        await("the row") { exists(rowMatcher) }

        assertEquals("opening the group reads nothing", ForumScript.UNREAD, script.unreadInChat)
    }

    private fun setApp() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(uiState = MainActivityUiState.SignedIn, navController = rememberNavController())
            }
        }
        val unread = resources.getQuantityString(ChatsR.plurals.chat_list_a11y_unread_topics, 1, 1)
        await("a row with one unread topic") { exists(rowMatcher) && row().contains(unread) }
    }

    private fun back() = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    /** What the group's row says to a screen reader. */
    private fun row(): String =
        composeRule
            .onNode(rowMatcher)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .joinToString()

    private val rowMatcher = rowOf(ForumScript.TITLE)
    private val topicMatcher = rowOf(ForumScript.TOPIC_NAME)

    /** The row whose description starts with [name]: a chat's in the chat list, a topic's in its group. */
    private fun rowOf(name: String) =
        SemanticsMatcher("row of $name") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                .orEmpty()
                .any { it.startsWith("$name,") }
        } and hasClickAction()

    private fun exists(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** The screens' state comes from a background dispatcher, [ForumScript]'s counts from the main thread. */
    private fun await(
        what: String,
        condition: () -> Boolean,
    ) {
        composeRule.waitUntil(what, TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            condition()
        }
    }

    private val resources get() = RuntimeEnvironment.getApplication().resources

    private companion object {
        /** Where a row's title is, as a share of its height. */
        const val TITLE_LINE = 0.2f

        const val TIMEOUT_MILLIS = 5_000L
    }
}

/**
 * One forum with two topics, General, read, and [TOPIC_NAME] with [UNREAD] unread messages. Its counts change as in
 * TDLib's `MessagesManager::view_messages`: from a topic's history the topic's alone, with `force_read` the chat's.
 * It shows its topics as a list, or as tabs of its conversation where it [showsTabs].
 */
internal class ForumScript(
    private val tdlib: FakeTdlibClient,
    showsTabs: Boolean = false,
) {
    @Volatile
    private var readInTopic = FIRST - 1

    @Volatile
    private var readInChat = FIRST - 1

    /** Whether the topic's messages have been given down to its first one, after which nothing more loads. */
    @Volatile
    var isTopicLoaded = false
        private set

    val unreadInTopic get() = messages.count { it.id > readInTopic }
    val unreadInChat get() = messages.count { it.id > readInChat }

    /** Oldest first. */
    private val messages =
        List(UNREAD) { index ->
            TdApiFixtures
                .message(id = FIRST + index, chatId = FORUM, content = TdApiFixtures.messageText("Build $index"))
                .inTopic(TdApi.MessageTopicForum(TOPIC))
        }

    init {
        val announced = AtomicBoolean(false)
        tdlib.on(TdApi.LoadChats::class) {
            if (announced.compareAndSet(false, true)) {
                tdlib.emit(TdApiFixtures.updateUser(TdApiFixtures.user(id = 42)))
                val group = TdApiFixtures.supergroup(id = GROUP, isForum = true).also { it.hasForumTabs = showsTabs }
                tdlib.emit(TdApiFixtures.updateSupergroup(group))
                tdlib.emit(TdApiFixtures.updateNewChat(chat()))
                TdResult.Success(TdApi.Ok())
            } else {
                // TDLib's answer once a chat list is loaded completely.
                TdResult.Failure(TdError(404, "Not Found"))
            }
        }
        tdlib.on(TdApi.GetForumTopics::class) {
            TdResult.Success(TdApi.ForumTopics(2, arrayOf(general(), topic()), 0, 0, 0))
        }
        tdlib.on(TdApi.GetForumTopic::class) { TdResult.Success(if (it.forumTopicId == TOPIC) topic() else general()) }
        tdlib.on(TdApi.GetForumTopicHistory::class) {
            val history = if (it.forumTopicId == TOPIC) messages.reversed() else emptyList()
            val page = with(ChatsScript) { history.page(it.fromMessageId, it.offset, it.limit) }
            // Asked for what is older than the first message, which comes with the messages before it.
            if (it.forumTopicId == TOPIC && it.offset == 0 && it.fromMessageId == FIRST) isTopicLoaded = true
            TdResult.Success(TdApiFixtures.messages(*page.toTypedArray()))
        }
        tdlib.on(TdApi.GetMessageLocally::class) { request ->
            messages.firstOrNull { it.id == request.messageId }?.let { TdResult.Success(it) }
                ?: TdResult.Failure(TdError(404, "Not Found"))
        }
        tdlib.on(TdApi.GetChat::class) { TdResult.Success(chat()) }
        tdlib.on(TdApi.OpenChat::class, TdResult.Success(TdApi.Ok()))
        tdlib.on(TdApi.CloseChat::class, TdResult.Success(TdApi.Ok()))
        tdlib.on(TdApi.ViewMessages::class) { view(it) }
    }

    private suspend fun view(request: TdApi.ViewMessages): TdResult<TdApi.Ok> {
        val newest = request.messageIds.max()
        if (request.source is TdApi.MessageSourceForumTopicHistory) {
            readInTopic = maxOf(readInTopic, newest)
            tdlib.emit(
                TdApi.UpdateForumTopic(
                    FORUM,
                    TOPIC,
                    false,
                    readInTopic,
                    0,
                    0,
                    0,
                    0,
                    topic().notificationSettings,
                    null,
                ),
            )
        } else if (request.forceRead) {
            readInChat = maxOf(readInChat, newest)
            tdlib.emit(TdApi.UpdateChatReadInbox(FORUM, readInChat, unreadInChat))
        }
        return TdResult.Success(TdApi.Ok())
    }

    private fun chat() =
        TdApiFixtures.chat(
            id = FORUM,
            type = TdApi.ChatTypeSupergroup(GROUP, false),
            title = TITLE,
            lastMessage = messages.last(),
            unreadCount = unreadInChat,
            lastReadInboxMessageId = readInChat,
        )

    private fun general() = forumTopic(TdApi.MessageTopicForum(GENERAL).forumTopicId, "General", null, 0)

    private fun topic() = forumTopic(TOPIC, TOPIC_NAME, messages.last(), unreadInTopic)

    private fun forumTopic(
        id: Int,
        name: String,
        lastMessage: TdApi.Message?,
        unread: Int,
    ) = TdApi.ForumTopic().also {
        it.info =
            TdApi.ForumTopicInfo().also { info ->
                info.chatId = FORUM
                info.forumTopicId = id
                info.name = name
                info.icon = TdApi.ForumTopicIcon(0x6FB9F0, 0)
                info.creatorId = TdApi.MessageSenderUser(42)
                info.isGeneral = id == GENERAL
            }
        it.lastMessage = lastMessage
        it.unreadCount = unread
        it.lastReadInboxMessageId = readInTopic
        it.notificationSettings = TdApi.ChatNotificationSettings()
    }

    companion object {
        const val TITLE = "Kyra Labs"
        const val TOPIC_NAME = "Releases"
        const val UNREAD = 5
        const val FORUM = -1_000_000_000_006L

        private const val GROUP = 6L
        private const val GENERAL = 1
        private const val TOPIC = 7
        private const val FIRST = 701L
    }
}
