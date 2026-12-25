package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.attach.label
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The attach menu's room under a reply strip and a link preview strip (`docs/DESIGN_SYSTEM.md` §6 Composer): the three
 * stack above the field in that order, the bar stays under the top bar, and the options scroll where they must.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ComposerFullBarTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { ComposerFullBarRobot(composeRule) }

    @Test
    fun `from the top, the reply strip, the link preview strip, the menu and the field's row`() {
        robot.showFull()

        val reply = robot.replyStrip()
        val link = robot.linkStrip()
        val menu = robot.menuArea().boundsInRoot
        val row = robot.fieldRow().minOf { it.fetchSemanticsNode().boundsInRoot.top }

        assertTrue("reply $reply, link $link", reply.bottom <= link.top)
        assertTrue("link $link, menu $menu", link.bottom <= menu.top)
        assertTrue("menu $menu, field's row at $row", menu.bottom <= row)
    }

    @Test
    fun `on a phone 360 dp wide the menu stays below the top bar`() = assertUnderTheTopBar()

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at 200 percent font the menu stays below the top bar`() = assertUnderTheTopBar()

    @Test
    @Config(qualifiers = SHORT_PHONE)
    fun `on a short phone every option still shows, without scrolling`() {
        assertUnderTheTopBar()

        assertEquals(0f, robot.menuScrollRange())
        val bottom = robot.menuArea().boundsInRoot.bottom
        AttachOption.entries.forEach {
            val name = RuntimeEnvironment.getApplication().getString(it.label)
            val label = robot.labelBottom(name)
            assertTrue("$name ends at $label, the menu at $bottom", label <= bottom)
        }
    }

    @Test
    @Config(qualifiers = SHORTER_PHONE)
    fun `with less height the options scroll, down to the last`() = assertScrollsToTheLast()

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at 200 percent font the options scroll, down to the last`() = assertScrollsToTheLast()

    @Test
    @Config(qualifiers = SHORT_PHONE, fontScale = FONT_SCALE_200)
    fun `on a short phone at 200 percent font the options scroll, down to the last`() {
        robot.showFull()

        assertTrue(robot.menuScrollRange() > 0f)
        robot.menu
            .option("Checklist")
            .performScrollTo()
            .assertIsDisplayed()
        val bar = robot.menu.bar.boundsInRoot
        assertTrue("$bar under ${robot.topBarBottom}", bar.top >= robot.topBarBottom)
    }

    private fun assertUnderTheTopBar() {
        robot.showFull()

        val bar = robot.menu.bar.boundsInRoot
        val menu = robot.menuArea().boundsInRoot
        assertTrue("bar $bar under ${robot.topBarBottom}", bar.top >= robot.topBarBottom)
        assertTrue("menu $menu under ${robot.topBarBottom}", menu.top >= robot.topBarBottom)
    }

    /** The first row is whole before any scrolling; the last option is reached by it. */
    private fun assertScrollsToTheLast() {
        robot.showFull()

        assertTrue(robot.menuScrollRange() > 0f)
        val bottom = robot.menuArea().boundsInRoot.bottom
        val label = robot.labelBottom("Gallery")
        assertTrue("the first row ends at $label, the menu at $bottom", label <= bottom)
        robot.menu
            .option("Checklist")
            .performScrollTo()
            .assertIsDisplayed()
        val button = robot.menu.option("Checklist").fetchSemanticsNode()
        assertEquals(button.wholeBounds().height, button.boundsInRoot.height)
    }
}
