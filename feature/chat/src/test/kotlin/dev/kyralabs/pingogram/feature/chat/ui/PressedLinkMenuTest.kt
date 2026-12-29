package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The menu of a long-pressed link ([PressedLinkMenu], [ActionsOpener.onPressedPart]): over the conversation, its
 * address over "Open link" and "Copy link", which act on that link alone and close it; the message's own actions do
 * not open. Where its lift shows no such menus, a long press anywhere keeps opening the message's actions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PressedLinkMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private val haptics = mutableListOf<HapticFeedbackType>()
    private val lift = MessageLiftState(showsPartMenus = true)

    private fun opener(lift: MessageLiftState) =
        ActionsOpener(
            messageId = MESSAGE,
            onEvent = { events += it },
            haptics =
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        haptics += hapticFeedbackType
                    }
                },
            lift = lift,
            press = BubblePress(snap()),
        )

    private fun setScreen() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatScreen(state = ChatPreviewData.groupChat, onEvent = { events += it }, onBack = {}, lift = lift)
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a long-pressed link opens its own menu, with a haptic, and not the message's actions`() {
        val showLink = requireNotNull(opener(lift).onPressedPart)

        showLink(PressedPart.Link(URL, BOUNDS))

        assertEquals(PressedPart.Link(URL, BOUNDS), lift.link)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
        assertEquals(listOf<ChatEvent>(), events)
        assertNull(lift.anchor)
    }

    @Test
    fun `a long-pressed button without a link does nothing`() {
        requireNotNull(opener(lift).onPressedPart)(PressedPart.Inert)

        assertNull(lift.link)
        assertEquals(listOf<HapticFeedbackType>(), haptics)
        assertEquals(listOf<ChatEvent>(), events)
    }

    @Test
    fun `where links have no menus, the long press keeps opening the message's actions`() {
        assertNull(opener(MessageLiftState()).onPressedPart)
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

    @Test
    fun `a button stays pressed while its menu is open`() {
        setScreen()
        val button = MutableInteractionSource()
        val interactions = mutableListOf<Interaction>()
        val collecting =
            CoroutineScope(Dispatchers.Unconfined).launch { button.interactions.collect { interactions += it } }

        lift.showLink(PressedPart.Link(URL, BOUNDS, pressed = button))
        composeRule.waitForIdle()
        val press = interactions.single() as PressInteraction.Press
        lift.closeLink()
        composeRule.waitForIdle()

        assertEquals(press, (interactions.last() as PressInteraction.Release).press)
        collecting.cancel()
    }

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val MESSAGE = 25L
        const val URL = "https://example.org/page"
        val BOUNDS = Rect(40f, 300f, 240f, 340f)
        val LONG_URL = "https://example.org/" + "path/".repeat(60) + "end"
        const val URL_PART = 12
    }
}
