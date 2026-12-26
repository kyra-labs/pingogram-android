package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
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
 * What the conversation holds back while a message's menu covers it (`docs/DESIGN_SYSTEM.md` §6 "Message actions"): a
 * message that arrives neither moves the list nor counts as read.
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

    private fun seen() = robot.events.filterIsInstance<ChatEvent.MessagesVisible>().map { it.messageIds }

    private companion object {
        val NEWEST = ChatPreviewData.bubble(id = 41, "Hello", time = "9:31 AM")
    }
}
