package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotReplyUiState
import dev.kyralabs.pingogram.feature.chat.ui.preview.BotKeyboardPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The attach menu's room (`docs/DESIGN_SYSTEM.md` §6 "Attach menu"): it stays under the top bar, the keyboard making
 * way where it must and the options scrolling after that, and it and what shows in the keyboard's place take turns.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AttachMenuRoomTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val menu by lazy { AttachMenuRobot(composeRule) }

    @Test
    fun `where the menu fits above the keyboard, the keyboard stays`() {
        menu.setScreen()
        menu.setKeyboard(PHONE_KEYBOARD)

        menu.open()

        assertEquals(0, menu.keyboardHides)
        menu.option("Checklist").assertIsDisplayed()
        assertUnderTheTopBar()
    }

    @Test
    @Config(qualifiers = SPLIT_SCREEN)
    fun `where it does not fit, the keyboard goes down, and then it does`() {
        menu.setScreen()
        menu.setKeyboard(PHONE_KEYBOARD)

        menu.open()

        assertEquals(1, menu.keyboardHides)
        menu.option("Checklist").assertIsDisplayed()
        assertUnderTheTopBar()
    }

    @Test
    @Config(qualifiers = SPLIT_SCREEN)
    fun `a keyboard that comes up later without room closes the menu and stays`() {
        menu.setScreen()
        menu.open()

        menu.setKeyboard(PHONE_KEYBOARD)
        composeRule.waitForIdle()

        assertFalse(menu.hasOptions)
        assertEquals(0, menu.keyboardHides)
    }

    @Test
    @Config(qualifiers = SHORT_LANDSCAPE, fontScale = 2f)
    fun `in landscape the options scroll under the top bar, down to the last`() {
        menu.setScreen()

        menu.open()

        assertUnderTheTopBar()
        menu.option("Checklist").performScrollTo().assertIsDisplayed()
        assertUnderTheTopBar()
    }

    @Test
    fun `the menu and the emoji panel close each other`() {
        menu.setScreen()
        menu.open()

        composeRule.onNodeWithContentDescription(EMOJI).performClick()
        composeRule.waitForIdle()
        assertFalse(menu.hasOptions)
        composeRule.onNodeWithContentDescription(EMOJI).assertDoesNotExist()

        menu.open()
        assertTrue(menu.hasOptions)
        composeRule.onNodeWithContentDescription(EMOJI).assertIsDisplayed()
    }

    @Test
    fun `a bot's keyboard steps aside for the menu and comes back after it`() {
        menu.setScreen(reply = BotReplyUiState(BotKeyboardPreviewData.keyboard))
        composeRule.onNodeWithContentDescription(HIDE_BOT_KEYBOARD).assertIsDisplayed()

        menu.open()
        composeRule.onNodeWithContentDescription(SHOW_BOT_KEYBOARD).assertIsDisplayed()

        menu.back { onBackPressed() }
        assertFalse(menu.hasOptions)
        composeRule.onNodeWithContentDescription(HIDE_BOT_KEYBOARD).assertIsDisplayed()
    }

    @Test
    fun `the bot keyboard's toggle closes the menu for it`() {
        menu.setScreen(reply = BotReplyUiState(BotKeyboardPreviewData.keyboard))
        menu.open()

        composeRule.onNodeWithContentDescription(SHOW_BOT_KEYBOARD).performClick()
        composeRule.waitForIdle()

        assertFalse(menu.hasOptions)
        composeRule.onNodeWithContentDescription(HIDE_BOT_KEYBOARD).assertIsDisplayed()
    }

    private fun assertUnderTheTopBar() {
        val title = composeRule.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        val bar = menu.bar.boundsInRoot
        assertTrue("$bar under $title", bar.top >= title.bottom)
    }

    private companion object {
        /** 300 dp at the windows' density. */
        const val PHONE_KEYBOARD = 900
        const val SPLIT_SCREEN = "w411dp-h480dp-xxhdpi"
        const val SHORT_LANDSCAPE = "w640dp-h320dp-land-xxhdpi"
        const val EMOJI = "Emoji and stickers"
        const val SHOW_BOT_KEYBOARD = "Show bot keyboard"
        const val HIDE_BOT_KEYBOARD = "Show keyboard"
    }
}
