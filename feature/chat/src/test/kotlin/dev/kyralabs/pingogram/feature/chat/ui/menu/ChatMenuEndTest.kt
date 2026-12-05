package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatTopBar
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The end of the conversation's "More options" (owner decision 2026-12-04): reporting, clearing, leaving or deleting
 * the chat, in a group of its own after the menu's other items ([rememberChatMenuEnd]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatMenuEndTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<Any>()

    @Test
    fun `a private chat's menu ends with clearing its history and deleting it, after search`() {
        setMenu(ChatMenuUiState(canClearHistory = true, deleteKind = DeleteKind.DeleteChat))

        openMore()
        val search = top(R.string.search_open)
        val clear = top(R.string.chat_menu_clear_history)
        val delete = top(R.string.chat_menu_delete)
        assertTrue(search < clear && clear < delete)
        composeRule.assertAccessible()
        composeRule.onNodeWithText(string(R.string.chat_menu_clear_history)).performClick()

        assertEquals(listOf<Any>(ChatMenuEvent.ClearHistory), events)
    }

    @Test
    fun `a group's menu offers reporting it and leaving it`() {
        setMenu(ChatMenuUiState(canReport = true, deleteKind = DeleteKind.LeaveGroup))

        openMore()
        composeRule.onNodeWithText(string(R.string.action_bar_report)).performClick()
        openMore()
        composeRule.onNodeWithText(string(R.string.chat_menu_leave_group)).performClick()

        assertEquals(listOf("report", ChatMenuEvent.Delete(TITLE)), events)
    }

    @Test
    fun `a channel's menu offers leaving it`() {
        setMenu(ChatMenuUiState(canReport = true, deleteKind = DeleteKind.LeaveChannel))

        openMore()

        composeRule.onNodeWithText(string(R.string.chat_menu_leave_channel)).assertExists()
    }

    private fun openMore() {
        composeRule.onNodeWithContentDescription(string(R.string.chat_more_options)).performClick()
        composeRule.waitForIdle()
    }

    private fun top(
        @StringRes id: Int,
    ) = composeRule.onNodeWithText(string(id)).getBoundsInRoot().top

    private fun setMenu(state: ChatMenuUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val end = rememberChatMenuEnd(state, TITLE, { events += it }) { events += "report" }
                CompositionLocalProvider(LocalChatMenuEnd provides end) {
                    ChatTopBar(
                        header = ChatPreviewData.privateChat.header,
                        onBack = {},
                        onSearch = { events += "search" },
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        val TITLE = UiText.Plain("Ada")
    }
}
