package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The folder tabs' unread counts (`REQUIREMENTS.md` FR-X10): shown and told to screen readers by default, neither
 * while Chat folders → "Unread counters" is off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabCountersTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun setTabs(
        counters: Boolean,
        includeMuted: Boolean = false,
        tabs: ImmutableList<FolderTab> = ChatListPreviewData.folders,
    ) = composeRule.setContent {
        PingogramTheme(dynamicColor = false) {
            CompositionLocalProvider(
                LocalChatSwipes provides
                    ChatSwipes(folderCounters = counters, folderCountersIncludeMuted = includeMuted),
            ) {
                FolderTabs(tabs = tabs, selectedFolderId = null, onSelect = {})
            }
        }
    }

    private fun countOf(text: String) =
        composeRule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun `by default each tab shows its count and tells it`() {
        setTabs(counters = true)

        composeRule.onNodeWithContentDescription("Work, 2 unread chats").assertExists()
        assertEquals(1, countOf("2"))
        composeRule.assertAccessible()
    }

    @Test
    fun `with counters off the tabs show and tell their names alone`() {
        setTabs(counters = false)

        composeRule.onNodeWithContentDescription("Work").assertExists()
        composeRule.onNodeWithContentDescription("Work, 2 unread chats").assertDoesNotExist()
        assertEquals(0, countOf("2"))
        assertEquals(0, countOf("4"))
        composeRule.assertAccessible()
    }

    @Test
    fun `including muted chats shows the full unread count and tells it`() {
        val tabs =
            persistentListOf(
                FolderTab.AllChats(unreadCount = 2, allUnreadCount = 5),
                FolderTab.Folder(id = 1, title = "Work", unreadCount = 1, allUnreadCount = 4),
            )
        setTabs(counters = true, includeMuted = true, tabs = tabs)

        composeRule.onNodeWithContentDescription("All chats, 5 unread chats").assertExists()
        composeRule.onNodeWithContentDescription("Work, 4 unread chats").assertExists()
        assertEquals(1, countOf("5"))
        assertEquals(1, countOf("4"))
        assertEquals(0, countOf("2"))
        composeRule.assertAccessible()
    }

    @Test
    fun `with counters off even muted counts stay hidden`() {
        val tabs =
            persistentListOf(
                FolderTab.AllChats(unreadCount = 2, allUnreadCount = 5),
                FolderTab.Folder(id = 1, title = "Work", unreadCount = 1, allUnreadCount = 4),
            )
        setTabs(counters = false, includeMuted = true, tabs = tabs)

        composeRule.onNodeWithContentDescription("Work").assertExists()
        composeRule.onNodeWithContentDescription("Work, 4 unread chats").assertDoesNotExist()
        assertEquals(0, countOf("5"))
        assertEquals(0, countOf("4"))
        composeRule.assertAccessible()
    }
}
