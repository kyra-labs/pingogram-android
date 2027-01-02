package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SecretChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.TopicsPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The conversation's top bar keeps search in "More options" (owner decision 2026-12-04): never a button of its own,
 * with the info page after it in groups and channels; back is a filled tonal button as "More options" is. The compact
 * header lists the detailed one's buttons in "More options" instead, each once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatTopBarMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private val haptics = RecordingHaptics()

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
        setTopBar(channel, ChatHeaderStyle.Detailed)

        composeRule.onNodeWithContentDescription(string(R.string.chat_notifications)).performClick()
        assertEquals(listOf("muted true"), events)
        assertEquals(listOf(HapticFeedbackType.ToggleOff), haptics.played)
        openMore()
        composeRule.onNodeWithText(string(R.string.search_open)).assertExists()
        composeRule.onNodeWithText(string(R.string.chat_channel_info)).assertExists()
    }

    @Test
    fun `a private chat's More options opens its wallpaper`() {
        setTopBar(ChatPreviewData.privateChat.header?.copy(canSetWallpaper = true))

        openMore()
        composeRule.onNodeWithText(string(R.string.chat_wallpaper)).performClick()

        assertEquals(listOf("wallpaper"), events)
    }

    @Test
    fun `a group offers no Chat wallpaper`() {
        setTopBar(ChatPreviewData.groupChat.header?.copy(opensChatInfo = true))
        openMore()
        composeRule.onAllNodesWithText(string(R.string.chat_wallpaper)).assertCountEquals(0)
    }

    @Test
    fun `a private chat without the wallpaper page offers no Chat wallpaper`() {
        setTopBar(ChatPreviewData.privateChat.header?.copy(canSetWallpaper = true), onOpenWallpaper = null)
        openMore()
        composeRule.onAllNodesWithText(string(R.string.chat_wallpaper)).assertCountEquals(0)
    }

    @Test
    fun `back is a button of its own`() {
        setTopBar(ChatPreviewData.privateChat.header)

        composeRule.onAllNodesWithContentDescription(string(R.string.chat_back)).assertCountEquals(1)
        composeRule.onNodeWithContentDescription(string(R.string.chat_back)).performClick()

        assertEquals(listOf("back"), events)
    }

    @Test
    fun `the compact header mutes a channel from More options, with no toggle in the bar`() {
        setTopBar(channel)

        composeRule.onAllNodes(hasContentDescription(string(R.string.chat_notifications))).assertCountEquals(0)
        openMore()
        composeRule.onNodeWithText(string(R.string.chat_mute)).performClick()

        assertEquals(listOf("muted true"), events)
    }

    @Test
    fun `the compact header offers a muted channel's unmute`() {
        setTopBar(channel?.copy(isMuted = true))

        openMore()
        composeRule.onNodeWithText(string(R.string.chat_unmute)).performClick()

        assertEquals(listOf("muted false"), events)
        assertEquals(listOf(HapticFeedbackType.ToggleOn), haptics.played)
    }

    @Test
    fun `the compact header mutes a private chat from More options, right after search`() {
        setTopBar(privateChat)

        openMore()
        val search = composeRule.onNodeWithText(string(R.string.search_open)).getBoundsInRoot()
        val mute = composeRule.onNodeWithText(string(R.string.chat_mute))
        assertTrue(search.top < mute.getBoundsInRoot().top)
        mute.performClick()

        assertEquals(listOf("muted true"), events)
    }

    @Test
    fun `the detailed header mutes a group from More options`() {
        setTopBar(ChatPreviewData.groupChat.header?.copy(canMute = true), ChatHeaderStyle.Detailed)

        openMore()
        composeRule.onNodeWithText(string(R.string.chat_mute)).performClick()

        assertEquals(listOf("muted true"), events)
    }

    @Test
    fun `the detailed header keeps a channel's mute to its toggle, not More options`() {
        setTopBar(channel, ChatHeaderStyle.Detailed)

        openMore()
        composeRule.onAllNodesWithText(string(R.string.chat_mute)).assertCountEquals(0)
    }

    @Test
    fun `a chat that cannot be muted, such as Saved Messages, offers no Mute`() {
        setTopBar(ChatPreviewData.privateChat.header?.copy(canMute = false))

        openMore()
        composeRule.onAllNodesWithText(string(R.string.chat_mute)).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.chat_unmute)).assertCountEquals(0)
    }

    @Test
    fun `the compact header lists a secret chat's timer and key in More options, not as buttons`() {
        setTopBar(SecretChatPreviewData.ready.header)

        composeRule
            .onAllNodes(hasClickAction() and hasContentDescription("Self-destruct timer", substring = true))
            .assertCountEquals(0)
        openMore()
        composeRule.onNodeWithText(string(R.string.secret_timer_title)).assertExists()
        composeRule.onNodeWithText(string(R.string.secret_key_button)).performClick()

        assertEquals(listOf("OpenKey"), events)
    }

    @Test
    fun `the detailed header keeps a secret chat's timer a button and not in More options`() {
        setTopBar(SecretChatPreviewData.ready.header, ChatHeaderStyle.Detailed)

        composeRule
            .onNode(hasClickAction() and hasContentDescription("Self-destruct timer", substring = true))
            .assertExists()
        openMore()
        composeRule.onAllNodesWithText(string(R.string.secret_timer_title)).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.secret_key_button)).assertCountEquals(0)
    }

    @Test
    fun `the compact header puts a forum's New topic in More options`() {
        setTopBar(TopicsPreviewData.header, topicAction = BarAction(R.string.topics_new, UiR.drawable.ic_add))
        composeRule.onAllNodes(hasContentDescription(string(R.string.topics_new))).assertCountEquals(0)

        openMore()
        composeRule.onNodeWithText(string(R.string.topics_new)).assertExists()
    }

    @Test
    fun `the compact header's avatar and name are one button`() {
        setTopBar(ChatPreviewData.groupChat.header?.copy(opensChatInfo = true))

        val title = hasClickAction() and hasText("Compose Developers", substring = true)
        composeRule.onAllNodes(title).assertCountEquals(1)
        composeRule.onNode(title).performClick()

        assertEquals(listOf("info"), events)
    }

    private val channel = ChatPreviewData.channel.header?.copy(opensChatInfo = true, isChannel = true, canMute = true)

    private val privateChat = ChatPreviewData.privateChat.header?.copy(canMute = true)

    private fun openMore() {
        composeRule.onNodeWithContentDescription(string(R.string.chat_more_options)).performClick()
        composeRule.waitForIdle()
    }

    private fun setTopBar(
        header: ChatHeader?,
        style: ChatHeaderStyle = ChatHeaderStyle.Compact,
        topicAction: BarAction? = null,
        onOpenWallpaper: (() -> Unit)? = { events += "wallpaper" },
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    ChatTopBar(
                        header = header,
                        onBack = { events += "back" },
                        onSecretChatEvent = { events += it.toString() },
                        onSearch = { events += "search" },
                        onOpenChatInfo = { events += "info" },
                        topicAction = topicAction,
                        onSetMuted = { events += "muted $it" },
                        onOpenWallpaper = onOpenWallpaper,
                        style = style,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)
}
