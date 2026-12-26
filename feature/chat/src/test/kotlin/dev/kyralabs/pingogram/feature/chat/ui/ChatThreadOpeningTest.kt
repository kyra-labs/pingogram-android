package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.ForwardInfo
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageOrigin
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.CHANNEL_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.SUPERGROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.supergroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where a post's comments open (`REQUIREMENTS.md` FR-C9), on the screen with its view model: never read, at the start,
 * the post at the top and the first comments below it, whatever unread count comes with them; some unread, at the
 * unread divider; all read, where the user left them, else at the newest one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatThreadOpeningTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testScope = TestScope()
    private lateinit var listState: LazyListState
    private var loadId = 0L

    /** The server's answer to the first load, which the conversation waits for with its composer on screen. */
    private val answered = CompletableDeferred<Unit>()

    private val loadedIds get() =
        messages.histories.value
            .getValue(DISCUSSION)
            .messages
            .map { it.id }

    /** The post as the discussion group has it: forwarded from the channel. */
    private fun post(
        id: Long = THREAD,
        content: MessageContent = MessageContent.Text(text(POST_TEXT), linkPreview = null),
        albumId: Long = 0,
    ) = message(
        id,
        chatId = DISCUSSION,
        content = content,
        mediaAlbumId = albumId,
        forwardInfo = ForwardInfo(MessageOrigin.Channel(CHANNEL_CHAT, id, ""), date = 0),
    )

    /** Opens the post's [comments] comments, read up to comment [lastRead] (0: never), at comment [at] if not null. */
    private fun open(
        comments: Int,
        lastRead: Int = 0,
        unread: Int = comments - lastRead,
        head: List<Message> = listOf(post()),
        at: Int? = null,
    ): ChatViewModel {
        chats.setChats(
            chat(id = DISCUSSION, type = ChatType.Supergroup(SUPERGROUP_ID, isChannel = false), title = "Channel chat"),
        )
        groups.supergroupMap.value = mapOf(SUPERGROUP_ID to supergroup(10, isChannel = false))
        threads.threads[DISCUSSION to THREAD] =
            MessageThread(
                chatId = DISCUSSION,
                threadId = THREAD,
                head = head.toImmutableList(),
                replyCount = comments,
                unreadCount = unread,
                lastReadInboxMessageId = if (lastRead > 0) comment(lastRead) else 0,
                lastReadOutboxMessageId = 0,
            )
        val all = (1..comments).map(::comment)
        messages.onLoadNewest = {
            answered.await()
            put(all.takeLast(PAGE), all, reachedStart = all.isEmpty())
        }
        messages.onLoadAround = { _, id ->
            answered.await()
            val older = all.filter { it <= id }.takeLast(PAGE - NEWER)
            put(older + all.filter { it > id }.take(NEWER), all, reachedStart = id <= THREAD)
        }
        messages.onLoadOlder = {
            val older = all.filter { it < loadedIds.last() }.takeLast(PAGE)
            put(older + loadedIds.reversed(), all, reachedStart = older.isEmpty())
        }
        messages.onLoadNewer = {
            val loaded = loadedIds.reversed()
            put(loaded + all.filter { it > loaded.last() }.take(PAGE), all, reachedStart = loaded.first() == comment(1))
        }
        val viewModel =
            with(testScope) {
                viewModel(
                    DISCUSSION,
                    handle = SavedStateHandle(),
                    messageId = at?.let(::comment),
                    topic = MessageTopic.Thread(THREAD),
                )
            }
        composeRule.setContent {
            val state by viewModel.uiState.collectAsState()
            PingogramTheme(dynamicColor = false) {
                val list = rememberLazyListState().also { listState = it }
                ChatScreen(state = state, onEvent = viewModel::onEvent, onBack = {}, listState = list)
            }
        }
        settle()
        answered.complete(Unit)
        settle()
        return viewModel
    }

    private fun comment(index: Int) = THREAD + ALBUM_SIZE + index

    /** Ends a load with comments [ids] of [all]. */
    private fun put(
        ids: List<Long>,
        all: List<Long>,
        reachedStart: Boolean,
    ): Outcome<Unit> {
        val bubbles = ids.map { message(it, chatId = DISCUSSION) }.toTypedArray()
        val history = history(*bubbles, reachedStart = reachedStart, reachedEnd = ids.lastOrNull() == all.lastOrNull())
        messages.setHistory(DISCUSSION, history.copy(loadId = ++loadId))
        return Outcome.Success(Unit)
    }

    /** Lets the list and the view model answer each other to the end. */
    private fun settle() {
        do {
            val before = loadId
            testScope.runCurrent()
            composeRule.waitForIdle()
            testScope.runCurrent()
            composeRule.waitForIdle()
        } while (loadId != before)
    }

    private fun boundsOf(text: String) =
        composeRule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private val listTop: Dp get() = composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).getUnclippedBoundsInRoot().top

    /** The list is at its start, where only the day stands above the post. */
    private fun assertAtStart() = assertFalse("Not at the start", listState.canScrollForward)

    /** The post is at the top, below the day, and the first comment below it. */
    private fun assertPostAtTopWithComments() {
        assertAtStart()
        val post = boundsOf(POST_TEXT)
        assertTrue("The post is at $post", post.top > listTop && post.top < listTop + MOST_ABOVE_POST)
        val first = "Message ${comment(1)}"
        composeRule.onNodeWithText(first, useUnmergedTree = true).assertIsDisplayed()
        assertTrue(boundsOf(first).top > post.bottom)
    }

    @Test
    fun `never read, they open at the start, the post at the top`() {
        open(comments = MANY)

        assertPostAtTopWithComments()
    }

    @Test
    fun `never read, with an unread count of 0, they open at the start too`() {
        open(comments = MANY, unread = 0)

        assertPostAtTopWithComments()
    }

    @Test
    fun `never read, nothing says where the unread ones start`() {
        val viewModel = open(comments = MANY)

        assertFalse("unread" in viewModel.outline())
    }

    @Test
    fun `a post without comments shows`() {
        open(comments = 0)

        composeRule.onNodeWithText(POST_TEXT, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a post with one comment shows both`() {
        open(comments = 1)

        composeRule.onNodeWithText(POST_TEXT, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Message ${comment(1)}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `an album as the post is at the top`() {
        val photo =
            MessageContent.Photo(
                photo = Photo(sizes = persistentListOf(), minithumbnail = null),
                caption = text(""),
                hasSpoiler = false,
                isSecret = false,
                showCaptionAboveMedia = false,
            )

        open(comments = MANY, head = (0L until ALBUM_SIZE).map { post(THREAD + it, photo, albumId = 9) })

        assertAtStart()
        composeRule.onNodeWithText("Message ${comment(1)}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a post taller than the screen shows its first lines`() {
        val tall = (1..TALL_LINES).joinToString("\n") { "Line $it" }

        open(comments = MANY, head = listOf(post(content = MessageContent.Text(text(tall), linkPreview = null))))

        assertAtStart()
        val post = boundsOf(tall)
        assertTrue("The post is at $post", post.top > listTop && post.top < listTop + MOST_ABOVE_POST)
    }

    @Test
    fun `some unread, they open at the unread divider`() {
        val viewModel = open(comments = MANY, lastRead = MANY / 2)

        assertEquals(AnchorTarget.Unread, viewModel.anchor.target)
        composeRule.onNodeWithText("Message ${comment(MANY / 2 + 1)}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `all read, they open at the newest comment`() {
        val viewModel = open(comments = MANY, lastRead = MANY)

        assertEquals(AnchorTarget.Newest, viewModel.anchor.target)
        composeRule.onNodeWithText("Message ${comment(MANY)}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `opened at a comment, never read or not, they open there`() {
        val viewModel = open(comments = MANY, at = MANY / 2)

        assertEquals(AnchorTarget.Message(comment(MANY / 2)), viewModel.anchor.target)
        composeRule.onNodeWithText("Message ${comment(MANY / 2)}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `left at a comment before, they open there again, although still never read`() {
        chatPlaces
            .place(DISCUSSION, MessageTopic.Thread(THREAD), SavedStateHandle())
            .shown(comment(MANY / 2))

        val viewModel = open(comments = MANY)

        assertEquals(
            AnchorTarget.Message(comment(MANY / 2), highlight = false, atBottom = true),
            viewModel.anchor.target,
        )
    }

    private companion object {
        const val DISCUSSION = -1_000_000_000_400L
        const val THREAD = 900L
        const val POST_TEXT = "The post"

        /** The messages of an album as the post, whose ids come before the comments'. */
        const val ALBUM_SIZE = 3L

        /** Comments that fill many screens and pages. */
        const val MANY = 200
        const val PAGE = 50
        const val NEWER = 30
        const val TALL_LINES = 200

        /** The day, the paddings, the sender and "Forwarded from" above the post's text. */
        val MOST_ABOVE_POST = 120.dp
    }
}
