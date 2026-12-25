package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** With both strips and the attach menu in the composer's bar, the field's row and the strips stay whole. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ComposerFullBarWholeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { ComposerFullBarRobot(composeRule) }

    @Test
    @Config(qualifiers = SHORT_PHONE)
    fun `on a short phone the field's row stays whole`() = assertRowStaysWhole()

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at 200 percent font the field's row stays whole`() = assertRowStaysWhole()

    @Test
    @Config(qualifiers = SHORT_PHONE)
    fun `on a short phone the menu takes nothing from the strips`() = assertStripsKeepTheirHeight()

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at 200 percent font the menu takes nothing from the strips`() = assertStripsKeepTheirHeight()

    @Test
    fun `both strips and the open menu are accessible`() {
        robot.showFull()

        composeRule.assertAccessible()
    }

    private fun assertRowStaysWhole() {
        robot.menu.setScreen()
        val plain = robot.fieldRow().map { it.fetchSemanticsNode().size.height }

        robot.addStrips()
        robot.menu.open()

        robot.fieldRow().zip(plain).forEach { (node, height) ->
            node.assertIsDisplayed()
            val semantics = node.fetchSemanticsNode()
            val bounds = semantics.boundsInRoot
            assertTrue("height $height", height > 0)
            assertEquals(height, semantics.size.height)
            assertEquals(semantics.wholeBounds(), bounds)
            assertTrue("$bounds in ${robot.windowHeight}", bounds.bottom <= robot.windowHeight)
        }
    }

    private fun assertStripsKeepTheirHeight() {
        robot.menu.setScreen()
        robot.addStrips()
        val reply = robot.replyStrip().height
        val link = robot.linkStrip().height

        robot.menu.open()

        assertEquals(reply, robot.replyStrip().height)
        assertEquals(link, robot.linkStrip().height)
    }
}
