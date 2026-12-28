package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The first frames of a message's menu ([MenuMotion.open], `docs/PERFORMANCE.md` §9): the one that composes it draws it
 * at its starting size, too transparent to see, and the springs start once that is drawn.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class MenuOpeningTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }

    @Test
    fun `its first frame is drawn as good as transparent, and only then the springs start`() {
        openToFirstFrame()

        val frames = mutableListOf(frame())
        while (frames.size < FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            frames += frame()
        }
        val end = robot.frames().last().text!!

        val still = frames.takeWhile { it.shown <= BARELY }
        assertEquals("Frames before the springs move", 3, still.size)
        assertTrue("Not drawn: ${still.map { it.shown }}", still.all { it.shown > 0f })
        assertTrue("Drawn only once: ${still.map { it.shown }}", still[1].shown != still[0].shown)
        assertEquals("The menu's width", 1, still.map { it.menuWidth }.distinct().size)
        assertEquals("The message's place", 1, still.map { it.message }.distinct().size)
        val first = frames[still.size]
        assertTrue("Fades in", first.shown < frames.last().shown && frames.last().shown < 1f)
        assertTrue("Grows from ${still[0].menuWidth} to ${first.menuWidth}", first.menuWidth > still[0].menuWidth)
        assertTrue("Moves", frames.last().message < still[0].message && end < frames.last().message)
    }

    @Test
    fun `closed in its first frame, it opens no more, however late its actions go`() {
        openToFirstFrame()
        robot.dismissesAtOnce = false
        val at = robot.copy()!!.boundsInWindow

        robot.closeNow()
        repeat(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue("Shows after all: ${robot.lift.visibility}", robot.lift.visibility <= BARELY)
            assertEquals(at, robot.copy()!!.boundsInWindow)
        }
        robot.update { it.copy(messageActions = null) }
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(1, robot.events.count { it is ChatEvent.DismissMessageActions })
        assertEquals(null, robot.copy())
        assertEquals(0f, robot.lift.visibility)
    }

    /** Holds the message and stops in the frame that composes its menu. */
    private fun openToFirstFrame() {
        robot.setScreen(TallMessages.shortPost)
        robot.hold(robot.rowBounds().center.y)
        while (robot.copy() == null) composeRule.mainClock.advanceTimeByFrame()
    }

    private fun frame(): Frame {
        val menu = composeRule.onNode(hasTestTag(MESSAGE_ACTIONS_TAG), useUnmergedTree = true).fetchSemanticsNode()
        return Frame(robot.lift.visibility, menu.boundsInWindow.width, robot.copy()!!.boundsInWindow.top)
    }

    /** How far the menu shows, how wide it is drawn, and where the message's text is. */
    private class Frame(
        val shown: Float,
        val menuWidth: Float,
        val message: Float,
    )

    private companion object {
        /** More of the menu than this can be seen. */
        const val BARELY = 0.01f
        const val FRAMES = 6
    }
}
