package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The conversation's top bar keeps search in "More options" (owner decision 2026-12-04): never a button of its own,
 * with the info page after it in groups and channels; back is a filled tonal button as "More options" is.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatTopBarMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    @Test
    fun `a private chat's search is in More options, not a button`() {
        setTopBar(ChatPreviewData.privateChat.header)

        composeRule.onAllNodes(hasContentDescription(string(R.string.search_open))).assertCountEquals(0)
        openMore()
        composeRule.onNodeWithText(string(R.string.search_open)).performClick()

        assertEquals(listOf("search"), events)
    }

    @Test
    fun `a group's More options has search, then the group's info`() {
        setTopBar(ChatPreviewData.groupChat.header?.copy(opensChatInfo = true))

        openMore()
        composeRule.onNodeWithText(string(R.string.search_open)).assertExists()
        composeRule.onNodeWithText(string(R.string.chat_group_info)).performClick()

        assertEquals(listOf("info"), events)
    }

    @Test
    fun `a channel keeps its notifications toggle beside More options, which has search and the channel's info`() {
        setTopBar(ChatPreviewData.channel.header?.copy(opensChatInfo = true, isChannel = true))

        composeRule.onNodeWithContentDescription(string(R.string.chat_notifications)).assertExists()
        openMore()
        composeRule.onNodeWithText(string(R.string.search_open)).assertExists()
        composeRule.onNodeWithText(string(R.string.chat_channel_info)).assertExists()
    }

    @Test
    fun `back is a button of its own`() {
        setTopBar(ChatPreviewData.privateChat.header)

        composeRule.onAllNodesWithContentDescription(string(R.string.chat_back)).assertCountEquals(1)
        composeRule.onNodeWithContentDescription(string(R.string.chat_back)).performClick()

        assertEquals(listOf("back"), events)
    }

    private fun openMore() {
        composeRule.onNodeWithContentDescription(string(R.string.chat_more_options)).performClick()
        composeRule.waitForIdle()
    }

    private fun setTopBar(header: ChatHeader?) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatTopBar(
                    header = header,
                    onBack = { events += "back" },
                    onSearch = { events += "search" },
                    onOpenChatInfo = { events += "info" },
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)
}
