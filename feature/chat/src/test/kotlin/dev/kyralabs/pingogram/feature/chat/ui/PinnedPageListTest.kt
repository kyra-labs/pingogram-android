package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageContent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageEvent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPagePreviewData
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
 * for the next older page, once for each page; a pinned document's download button reaches the page.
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

    private companion object {
        /** A page of pins, many more than the viewport holds. */
        const val PINS = 40
    }
}
