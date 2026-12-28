package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.ui.trace.MessageMenuTrace
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/** The section `openMessageMenu` ([MessageMenuTrace]) from a tap to what it opens, kept by Robolectric's trace. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class MessageMenuTraceTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }

    @Before
    fun resetTrace() = ShadowTrace.reset()

    /** The section lives as long as the process: none is left open for the next test. */
    @After
    fun endSection() = MessageMenuTrace.end()

    @Test
    fun `it runs from the tap until the menu shows, through the wait for a second tap`() {
        setScreen()

        tap { click(it) }
        assertEquals(1, open())
        // The frames before its springs start are drawn, but with nothing to see.
        while (robot.lift.visibility <= BARELY) {
            assertEquals(1, open())
            composeRule.mainClock.advanceTimeByFrame()
        }
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }

        assertTrue("Opened", robot.events.contains(ChatEvent.ShowMessageActions(TallMessages.POST)))
        assertEquals(0, open())
        assertEquals(1, ended())
    }

    @Test
    fun `a double tap, which opens no menu, ends it`() {
        setScreen()

        tap { doubleClick(it) }
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(0, open())
        assertEquals(1, ended())
    }

    @Test
    fun `a menu closed before it shows ends it`() {
        setScreen()

        tap { click(it) }
        while (robot.copy() == null) composeRule.mainClock.advanceTimeByFrame()
        assertEquals(1, open())
        robot.tapBeside()
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }

        assertEquals(null, robot.copy())
        assertEquals(0, open())
        assertEquals(1, ended())
    }

    @Test
    fun `a menu that a long press opens has none`() {
        setScreen()

        robot.hold(robot.rowBounds().center.y)
        robot.frames()

        assertEquals(0, open())
        assertEquals(0, ended())
    }

    private fun setScreen() {
        val reply =
            DoubleTapReaction(reaction = null, incoming = DoubleTapAction.Reply, outgoing = DoubleTapAction.Reply)
        robot.setScreen(TallMessages.shortPost) { screen ->
            CompositionLocalProvider(LocalDoubleTapReaction provides reply) { screen() }
        }
    }

    /** Does [gesture] on the message's text and stops the clock there. */
    private fun tap(gesture: TouchInjectionScope.(place: Offset) -> Unit) {
        val text = composeRule.onNodeWithText(TallMessages.START, substring = true, useUnmergedTree = true)
        val place = text.fetchSemanticsNode().boundsInWindow.center
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performTouchInput { gesture(place) }
    }

    private fun open() = ShadowTrace.getCurrentAsyncSections().count { it.sectionName == MessageMenuTrace.SECTION }

    private fun ended() = ShadowTrace.getPreviousAsyncSections().count { it.sectionName == MessageMenuTrace.SECTION }

    private companion object {
        /** More of the menu than this can be seen. */
        const val BARELY = 0.01f
    }
}
