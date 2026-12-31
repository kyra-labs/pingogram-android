package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageContent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageEvent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPagePreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toPersistentList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The pinned messages page's list is laid out as the conversation's (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages
 * page"): it opens at the newest pin, at the bottom, with older ones above, and scrolling up to the oldest loaded asks
 * for the next older page, once for each page; a pinned document's download button reaches the page, and a long press
 * opens the conversation's message menu, lifting the pin, or in its sheet where nothing is lifted.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedPageListTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the page opens at the newest pin, at the bottom, with the older ones above it`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(state = PinnedPagePreviewData.content, onEvent = {}, onBack = {})
            }
        }

        val newest =
            composeRule
                .onNodeWithText("Release notes", substring = true, useUnmergedTree = true)
                .getBoundsInRoot()
        val older =
            composeRule
                .onNodeWithText("Read this before reporting", substring = true, useUnmergedTree = true)
                .getBoundsInRoot()
        assertTrue("the newest pin below the one before it", newest.top >= older.bottom)
    }

    @Test
    fun `scrolling up to the oldest pin loaded asks for older ones, once for each page`() {
        val events = mutableListOf<PinnedPageEvent>()
        lateinit var listState: LazyListState
        val newest = PinnedPagePreviewData.items.first() as ChatItem.Bubble
        val pins = (PINS downTo 1).map { newest.copy(id = it.toLong()) }
        val state = PinnedPagePreviewData.content.copy(content = PinnedPageContent.Content(pins.toPersistentList()))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                listState = rememberLazyListState()
                PinnedMessagesScreen(state = state, onEvent = events::add, onBack = {}, listState = listState)
            }
        }
        val asked = { events.filterIsInstance<PinnedPageEvent.LoadOlder>().size }
        assertEquals("at the newest, nothing asked", 0, asked())

        composeRule.runOnIdle { listState.requestScrollToItem(PINS - 2) }
        composeRule.waitForIdle()
        composeRule.runOnIdle { listState.requestScrollToItem(PINS - 1) }
        composeRule.waitForIdle()

        assertEquals(1, asked())
    }

    @Test
    fun `every pin has a jump button in the share button's place, which jumps to it`() {
        val events = mutableListOf<PinnedPageEvent>()
        val bubbles = PinnedPagePreviewData.items.filterIsInstance<ChatItem.Bubble>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(state = PinnedPagePreviewData.content, onEvent = events::add, onBack = {})
            }
        }

        val buttons = composeRule.onAllNodesWithContentDescription("Jump to message", useUnmergedTree = true)
        buttons.assertCountEquals(bubbles.size)
        buttons[0].performClick()

        assertEquals(listOf(PinnedPageEvent.Jump(bubbles.first().id)), events.filterIsInstance<PinnedPageEvent.Jump>())
        composeRule.onAllNodesWithContentDescription("Share", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `Update Pingogram below a pin it cannot show reaches the page, and is left out where it offers no updates`() {
        val events = mutableListOf<PinnedPageEvent>()
        val pin = PinnedPagePreviewData.items.first() as ChatItem.Bubble
        val content = PinnedPageContent.Content(persistentListOf(pin.copy(content = MessageContent.Unsupported)))
        var state by mutableStateOf(PinnedPagePreviewData.content.copy(content = content, showsUpdateLink = true))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(state = state, onEvent = events::add, onBack = {})
            }
        }

        composeRule.onNodeWithText("Update Pingogram", useUnmergedTree = true).performClick()
        assertEquals(listOf(PinnedPageEvent.OpenUpdatePage), events.filterIsInstance<PinnedPageEvent.OpenUpdatePage>())

        state = state.copy(showsUpdateLink = false)
        composeRule.onNodeWithText("Update Pingogram", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a pinned document's download button asks the page to download its file`() {
        val events = mutableListOf<PinnedPageEvent>()
        val document =
            PinnedPagePreviewData.items
                .filterIsInstance<ChatItem.Bubble>()
                .firstNotNullOf { it.content as? MessageContent.Document }
        val fileId = document.document.file.id
        val transfers = ChatTransfers.of(persistentMapOf(fileId to FileState.NotDownloaded(4, canBeDownloaded = true)))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(
                    state = PinnedPagePreviewData.content,
                    onEvent = events::add,
                    onBack = {},
                    transfers = transfers,
                )
            }
        }

        composeRule.onNodeWithContentDescription("Download", useUnmergedTree = true).performClick()

        assertEquals(
            listOf(PinnedPageEvent.DownloadFile(fileId)),
            events.filterIsInstance<PinnedPageEvent.DownloadFile>(),
        )
    }

    @Test
    fun `a long press lifts a pin with the conversation's menu, whose items reach the page's menu`() {
        val events = mutableListOf<PinnedPageEvent>()
        val newest = PinnedPagePreviewData.items.filterIsInstance<ChatItem.Bubble>().first()
        composeRule.setContent {
            var actions by remember { mutableStateOf<MessageActionsSheet?>(null) }
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(
                    state = PinnedPagePreviewData.content,
                    onEvent = { event ->
                        events += event
                        val shown = (event as? PinnedPageEvent.Menu)?.event as? ChatEvent.ShowMessageActions
                        if (shown != null) actions = menuOf(shown.messageId)
                    },
                    onBack = {},
                    actions = actions,
                )
            }
        }

        composeRule.holdBubble("Release notes")
        composeRule.onNodeWithTag(LIFTED_MESSAGE_TAG).assertExists()
        composeRule.onNodeWithText("Unpin").performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(
                PinnedPageEvent.Menu(ChatEvent.ShowMessageActions(newest.id)),
                PinnedPageEvent.Menu(ChatEvent.Unpin(newest.id)),
            ),
            events.filterIsInstance<PinnedPageEvent.Menu>(),
        )
        assertTrue(events.none { it is PinnedPageEvent.Jump })
    }

    @Test
    fun `a tap on a pin opens its menu`() {
        val events = mutableListOf<PinnedPageEvent>()
        val newest = PinnedPagePreviewData.items.filterIsInstance<ChatItem.Bubble>().first()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(
                    state = PinnedPagePreviewData.content,
                    onEvent = { events += it },
                    onBack = {},
                )
            }
        }

        composeRule
            .onNodeWithText("Release notes", substring = true, useUnmergedTree = true)
            .performTouchInput { click() }
        composeRule.waitForIdle()

        assertEquals(
            listOf(PinnedPageEvent.Menu(ChatEvent.ShowMessageActions(newest.id))),
            events.filterIsInstance<PinnedPageEvent.Menu>(),
        )
    }

    @Test
    fun `a long press tells the menu which part of the page shows the pins, below its top bar`() {
        val lift = MessageLiftState()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(state = PinnedPagePreviewData.content, onEvent = {}, onBack = {}, lift = lift)
            }
        }

        composeRule.holdBubble("Release notes")

        val viewport = checkNotNull(lift.anchor?.row?.viewport())
        val back = composeRule.onNodeWithContentDescription("Back to chat").fetchSemanticsNode().boundsInWindow
        val page = composeRule.onRoot().fetchSemanticsNode().boundsInWindow
        assertTrue("$viewport below $back", viewport.top >= back.bottom)
        assertEquals("$viewport down to the end of $page", page.bottom, viewport.bottom, 1f)
    }

    @Test
    fun `the page scrolls with a long pin under its menu, and stays there once the menu is gone`() {
        val long = (TallMessages.channel.content as ChatContent.Content).items.first()
        lateinit var listState: LazyListState
        composeRule.setContent {
            var actions by remember { mutableStateOf<MessageActionsSheet?>(null) }
            listState = rememberLazyListState()
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(
                    state =
                        PinnedPagePreviewData.content.copy(
                            content = PinnedPageContent.Content(persistentListOf(long)),
                        ),
                    onEvent = { event ->
                        val shown = (event as? PinnedPageEvent.Menu)?.event as? ChatEvent.ShowMessageActions
                        if (event is PinnedPageEvent.Menu) actions = shown?.let { menuOf(it.messageId) }
                    },
                    onBack = {},
                    actions = actions,
                    listState = listState,
                )
            }
        }
        composeRule.holdBubble(TallMessages.START)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LIFTED_MESSAGE_TAG).performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        val scrolled = listState.firstVisibleItemScrollOffset
        assertTrue("Scrolled by $scrolled", scrolled > 0)

        composeRule.onRoot().performTouchInput { click(bottomRight - Offset(1f, 1f)) }
        composeRule.onNodeWithTag(LIFTED_MESSAGE_TAG).assertDoesNotExist()
        assertEquals(scrolled, listState.firstVisibleItemScrollOffset)
    }

    @Test
    fun `without a lifted pin the menu opens in its sheet, whose items reach the page's menu`() {
        val events = mutableListOf<PinnedPageEvent>()
        val newest = PinnedPagePreviewData.items.filterIsInstance<ChatItem.Bubble>().first()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(
                    state = PinnedPagePreviewData.content,
                    onEvent = events::add,
                    onBack = {},
                    actions = menuOf(newest.id),
                )
            }
        }

        composeRule.onNodeWithText("Copy text").performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(PinnedPageEvent.Menu(ChatEvent.Copy(newest.id))),
            events.filterIsInstance<PinnedPageEvent.Menu>(),
        )
    }

    private fun menuOf(messageId: Long) =
        MessageActionsSheet(
            messageId = messageId,
            reactionsMessageId = messageId,
            reactions = persistentListOf(),
            actions = persistentListOf(MessageAction.Copy, MessageAction.Unpin),
            canCopyText = true,
        )

    private companion object {
        /** A page of pins, many more than the viewport holds. */
        const val PINS = 40
    }
}
