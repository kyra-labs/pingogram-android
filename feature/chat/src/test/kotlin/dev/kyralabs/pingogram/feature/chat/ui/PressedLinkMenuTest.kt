package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The menu of a long-pressed link ([PressedLinkMenu], [MessageLiftState.link]): over the conversation, its address
 * over "Open link" and "Copy link", which act on that link alone and close it; an address too long for two lines
 * keeps its start and its end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PressedLinkMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private val lift = MessageLiftState(showsPartMenus = true)

    private fun setScreen() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatScreen(state = ChatPreviewData.groupChat, onEvent = { events += it }, onBack = {}, lift = lift)
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `the menu shows the link's address, and open link opens it, closing the menu`() {
        setScreen()
        lift.showLink(PressedPart.Link(URL, BOUNDS))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LINK_MENU_TAG).assertExists()
        composeRule.onNodeWithText(URL).assertExists()
        composeRule.onNodeWithText(string(R.string.message_action_open_link)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(ReplyEvent.OpenUrl(URL)), events.filterIsInstance<ReplyEvent>())
        assertNull(lift.link)
        composeRule.onNodeWithTag(LINK_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun `copy link copies it, closing the menu`() {
        setScreen()
        lift.showLink(PressedPart.Link(URL, BOUNDS))
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.message_action_copy_link)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(ReplyEvent.CopyUrl(URL)), events.filterIsInstance<ReplyEvent>())
        assertNull(lift.link)
    }

    @Test
    fun `an address longer than two lines keeps its start and its end`() {
        setScreen()
        lift.showLink(PressedPart.Link(LONG_URL, BOUNDS))
        composeRule.waitForIdle()

        composeRule
            .onNode(
                hasText(LONG_URL.take(URL_PART), substring = true) and
                    hasText(LONG_URL.takeLast(URL_PART), substring = true) and
                    hasText("\u2026", substring = true),
            ).assertExists()
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val URL = "https://example.org/page"
        val BOUNDS = Rect(40f, 300f, 240f, 340f)
        val LONG_URL = "https://example.org/" + "path/".repeat(60) + "end"
        const val URL_PART = 12
    }
}
