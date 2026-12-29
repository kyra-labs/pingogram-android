package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.feature.chat.ui.TallMessages.withNewest
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the conversation holds back while a message's actions cover it, in the floating menu or in their sheet
 * (`docs/DESIGN_SYSTEM.md` §6 "Message actions"): a message that arrives neither moves the list nor counts as read.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class HeldUnderMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }

    @Test
    fun `a message that arrives moves the list where no menu is open`() {
        robot.setScreen()
        val row = robot.rowTop()

        robot.update { it.withNewest(NEWEST) }

        assertTrue(robot.rowTop() < row)
        assertTrue(NEWEST.id in seen().last())
    }

    @Test
    fun `under the menu the list stays where it is, and only what shows after it counts as read`() {
        robot.setScreen()
        val row = robot.rowTop()
        composeRule.onRoot().performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertNotNull(robot.copy())
        val before = seen()

        robot.update { it.withNewest(NEWEST) }
        assertEquals("Under the menu", row, robot.rowTop(), 0f)
        assertEquals("Under the menu", before, seen())

        robot.tapBeside()
        composeRule.waitForIdle()
        assertNull(robot.copy())
        assertEquals("After it", row, robot.rowTop(), 0f)
        // Its top edge shows below the others.
        assertTrue("After it", NEWEST.id in seen().last())
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-mdpi")
    fun `in a window too short for the menu, the list stays where it is behind the sheet`() {
        robot.setScreen(lift = { rememberMessageLiftState() })

        holdsBehindSheet { composeRule.onRoot().performTouchInput { longClick() } }
    }

    @Test
    fun `the list stays where it is behind the reactions picker`() {
        robot.setScreen()
        val picker = ChatPreviewData.incomingMessageActions.copy(messageId = TallMessages.POST, showsPicker = true)

        holdsBehindSheet { robot.update { it.copy(messageActions = picker) } }
    }

    /** Opens the actions, expects them in their sheet, and a message that arrives then to wait until they close. */
    private fun holdsBehindSheet(open: () -> Unit) {
        val row = robot.rowTop()
        open()
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).assertExists()
        assertNull(robot.copy())
        val before = seen()
        // The messages moved up with the sheet.
        val behind = robot.rowTop()

        robot.update { it.withNewest(NEWEST) }
        assertEquals("Behind the sheet", behind, robot.rowTop(), 0f)
        assertEquals("Behind the sheet", before, seen())

        robot.update { it.copy(messageActions = null) }
        assertEquals("After it", row, robot.rowTop(), 0f)
        assertTrue("After it", NEWEST.id in seen().last())
    }

    private fun seen() = robot.events.filterIsInstance<ChatEvent.MessagesVisible>().map { it.messageIds }

    private companion object {
        val NEWEST = ChatPreviewData.bubble(id = 41, "Hello", time = "9:31 AM")
    }
}
