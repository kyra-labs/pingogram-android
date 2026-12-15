package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The message list stays where it is when a reaction is added or a message's reaction row appears or changes
 * (ROADMAP v2.8.0): the messages from the top of the screen down to the reacted one keep their places, and the row
 * pushes the newer messages below it down. At the newest message the list keeps showing the newest message instead.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MessageListReactionsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var listState: LazyListState

    private var state by mutableStateOf(longChat())

    @Test
    fun `a reaction row appearing keeps the reacted message and those above it in place`() {
        setScreen()
        scrollToMiddle()
        val reacted = middleEntry()
        val before = listState.layoutInfo

        react(reacted, THUMBS_UP)

        assertAnchored(before, listState.layoutInfo, reacted)
    }

    @Test
    fun `a reaction row going away keeps the message and those above it in place`() {
        setScreen()
        scrollToMiddle()
        val reacted = middleEntry()
        react(reacted, THUMBS_UP)
        val before = listState.layoutInfo

        react(reacted)

        assertAnchored(before, listState.layoutInfo, reacted)
    }

    @Test
    fun `at the newest message a reaction on it keeps the newest message in view`() {
        setScreen()
        val newest = listState.layoutInfo.entry(NEWEST_KEY)

        react(NEWEST_KEY, THUMBS_UP)

        val after = listState.layoutInfo.entry(NEWEST_KEY)
        assertEquals(newest.offset, after.offset)
        assertTrue(after.size > newest.size)
    }

    private fun setScreen() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val listState = rememberLazyListState().also { listState = it }
                ChatScreen(state = state, onEvent = {}, onBack = {}, listState = listState)
            }
        }
        composeRule.waitForIdle()
    }

    private fun scrollToMiddle() {
        composeRule.runOnIdle { listState.requestScrollToItem(SCROLLED_TO) }
        composeRule.waitForIdle()
    }

    /** A message near the middle of the screen, with messages above and below it. */
    private fun middleEntry(): Long {
        val visible = listState.layoutInfo.visibleItemsInfo.filter { it.key is Long }
        return visible[visible.size / 2].key as Long
    }

    private fun react(
        key: Long,
        vararg chips: ReactionChip,
    ) {
        val content = state.content as ChatContent.Content
        val items =
            content.items.map { item ->
                if (item !is ChatItem.Bubble || item.id != key) return@map item
                item.copy(reactions = chips.toList().toImmutableList())
            }
        state = state.copy(content = content.copy(items = items.toImmutableList()))
        composeRule.waitForIdle()
    }

    /**
     * The [reacted] message changed height while its top and every older message above it stayed where they were.
     * Offsets count from the bottom of the list (laid out from the newest message up): an entry's top is offset + size.
     */
    private fun assertAnchored(
        before: LazyListLayoutInfo,
        after: LazyListLayoutInfo,
        reacted: Long,
    ) {
        val now = after.entry(reacted)
        val was = before.entry(reacted)
        assertTrue("the reaction row did not change the message's height", now.size != was.size)
        assertEquals("the reacted message's top moved", was.offset + was.size, now.offset + now.size)
        val older = before.visibleItemsInfo.filter { it.key is Long && (it.key as Long) < reacted }
        assertTrue(older.isNotEmpty())
        for (entry in older) {
            assertEquals("message ${entry.key} moved", entry.offset, after.entry(entry.key).offset)
        }
    }

    private fun LazyListLayoutInfo.entry(key: Any): LazyListItemInfo = visibleItemsInfo.single { it.key == key }

    /** [MESSAGES] incoming messages, newest first as the list takes them, with ids from [MESSAGES] down. */
    private fun longChat(): ChatUiState {
        val today = UiText.resource(R.string.chat_date_today)
        val items: List<ChatItem> = (1L..MESSAGES).map(::bubble) + ChatItem.DateSeparator(epochDay = 1, date = today)
        return ChatUiState(
            header = ChatPreviewData.privateChat.header,
            content = ChatContent.Content(items.toImmutableList(), reachedStart = true, isLoadingOlder = false, null),
        )
    }

    /** The incoming message [index] entries from the newest, one or two lines long. */
    private fun bubble(index: Long): ChatItem.Bubble {
        val id = MESSAGES - index + 1
        val text = FormattedText(if (id % 3 == 0L) "Message $id, a longer one that takes two lines" else "Message $id")
        return ChatItem.Bubble(
            id = id,
            isOutgoing = false,
            position = GroupPosition.Single,
            sender = UiText.Plain("Ada"),
            senderId = 2,
            showsSenderName = false,
            avatar = null,
            hasAvatarColumn = false,
            time = "9:41 AM",
            isEdited = false,
            status = null,
            forwardedFrom = null,
            reply = null,
            content = MessageContent.Text(text, linkPreview = null),
            contentLabel = null,
            text = text,
            spoilersRevealed = false,
            linkPreview = null,
            reactions = persistentListOf(),
            date = UiText.resource(R.string.chat_date_today),
        )
    }

    private fun FormattedText(text: String) = FormattedText(text, persistentListOf())

    private companion object {
        const val MESSAGES = 80L

        /** The newest message's key: its id. */
        const val NEWEST_KEY = MESSAGES

        /** An entry in the middle of the list. */
        const val SCROLLED_TO = 30

        val THUMBS_UP = ReactionChip(ReactionLabel.Emoji("👍"), count = 1, isChosen = true)
    }
}
