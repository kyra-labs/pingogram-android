package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeWithVelocity
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.feature.chat.ui.TallMessageRobot.Companion.top
import dev.kyralabs.pingogram.feature.chat.ui.TallMessages.withNewest
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The conversation under the menu of a message three screens tall (`docs/DESIGN_SYSTEM.md` §6 "Message actions"): it
 * scrolls with the message's copy, stays where the user left it as the menu closes, and neither counts as read nor
 * moves by itself before that.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class TallMessagePageTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }

    @Test
    fun `the list scrolls with the copy, which stays right over its row`() {
        open(top = MIDDLE)
        val lifted = robot.copy()!!.top()

        listOf(-200f, 90f, -40f).forEach { by ->
            drag(by)
            assertEquals("After $by", robot.rowTop() + BUBBLE_PADDING, robot.copy()!!.top(), 1f)
        }
        assertTrue(robot.copy()!!.top() < lifted - 50f)
    }

    @Test
    fun `closing it leaves every line where the user scrolled it to`() {
        open(top = MIDDLE)
        drag(by = -200f)

        assertStaysWhileClosing()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-mdpi", fontScale = 2f)
    fun `so it does with large text on a small phone`() = assertScrollsAndStays()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun `so it does on a tablet`() = assertScrollsAndStays()

    @Test
    fun `so it does right to left`() =
        assertScrollsAndStays { screen ->
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = screen)
        }

    /** Scrolls the copy by a drag on it, and checks that its row goes along and stays there. */
    private fun assertScrollsAndStays(around: @Composable (@Composable () -> Unit) -> Unit = { it() }) {
        robot.setScreen(around = around)
        robot.scrollTopTo(-robot.rowBounds().height / 3)
        composeRule.onRoot().performTouchInput { longClick() }
        composeRule.waitForIdle()
        val row = robot.rowTop()

        composeRule.onNode(hasTestTag(LIFTED_MESSAGE_TAG)).performTouchInput { drag(center, by = -100f) }
        composeRule.waitForIdle()
        assertTrue("Scrolled", robot.rowTop() < row - 50f)

        assertStaysWhileClosing()
    }

    @Test
    fun `a message that had to move for its pressed line stays too, once the user scrolled`() {
        open(top = MIDDLE, at = LOW)
        assertTrue("Moved", robot.rowTop() + BUBBLE_PADDING - robot.copy()!!.top() > 100f)

        drag(by = -60f)

        assertStaysWhileClosing()
    }

    @Test
    fun `opened by a key near its start, it scrolls just as far as the finger`() {
        lateinit var inputModes: InputModeManager
        robot.setScreen { screen ->
            inputModes = LocalInputModeManager.current
            screen()
        }
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
        composeRule.onNodeWithContentDescription(TallMessages.START, substring = true).requestFocus()
        robot.scrollTopTo(START)
        composeRule.onRoot().performKeyInput { pressKey(Key.Menu) }
        composeRule.waitForIdle()
        val lifted = robot.copy()!!.top()

        drag(by = -100f)
        val once = robot.copy()!!.top()
        drag(by = -100f)

        assertEquals("$lifted, then $once", once - lifted, robot.copy()!!.top() - once, 1f)
        assertStaysWhileClosing()
    }

    @Test
    fun `where the chat ends, the copy goes on alone, and only that part goes back`() {
        robot.setScreen()
        val last = robot.rowTop()
        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, HELD)) }
        composeRule.waitForIdle()

        repeat(SWIPES) { drag(by = -300f) }
        assertEquals("The list is at its end", last, robot.rowTop(), 1f)
        assertTrue("The copy went on", robot.copy()!!.top() < last - 100f)

        assertReturnsTo(last)
    }

    @Test
    fun `where the chat starts, the copy goes on alone too`() {
        robot.setScreen(
            TallMessages.channel.run {
                val post = (content as ChatContent.Content).items.first() as ChatItem.Bubble
                copy(content = ChatPreviewData.content(post))
            },
        )
        robot.scrollToStart()
        val first = robot.rowTop()
        // As the finger is on the first lines, the copy starts in its room, which starts higher than the list.
        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, first + 60f)) }
        composeRule.waitForIdle()

        repeat(SWIPES) { drag(by = 300f) }

        assertEquals("The list is at its start", first, robot.rowTop(), 1f)
        assertReturnsTo(first)
    }

    @Test
    fun `a drag beside the message scrolls it too, and a tap there closes the menu`() {
        open(top = MIDDLE)
        val before = robot.rowTop()

        composeRule.onRoot().performTouchInput { drag(Offset(right - 2f, HELD), by = -120f) }
        composeRule.waitForIdle()
        assertTrue("Scrolled", robot.rowTop() < before - 50f)
        assertEquals(robot.rowTop() + BUBBLE_PADDING, robot.copy()!!.top(), 1f)

        close()
    }

    @Test
    fun `the mouse wheel scrolls it, over the message and beside it`() {
        open(top = MIDDLE)

        listOf(Offset(200f, HELD), Offset(400f, HELD)).forEach { place ->
            val before = robot.rowTop()
            composeRule.onRoot().performMouseInput {
                moveTo(place)
                scroll(delta = 2f)
            }
            composeRule.waitForIdle()
            assertTrue("At $place", robot.rowTop() < before - 20f)
            assertEquals(robot.rowTop() + BUBBLE_PADDING, robot.copy()!!.top(), 1f)
        }
    }

    @Test
    fun `a fling goes on, the list with it, and a tap on it only stops it`() {
        open(top = MIDDLE)
        fling()

        composeRule.onRoot().performTouchInput { click(Offset(centerX, HELD)) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(robot.rowTop() + BUBBLE_PADDING, robot.copy()!!.top(), 1f)
    }

    @Test
    fun `back closes it in the middle of a fling, which ends there`() {
        open(top = MIDDLE)
        fling()

        assertStaysWhileClosing {
            composeRule.runOnUiThread {
                composeRule.activity.onBackPressedDispatcher
                    .onBackPressed()
            }
        }
    }

    /** Flings the copy up and leaves it on its way, the clock stopped. */
    private fun fling() {
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performTouchInput {
            swipeWithVelocity(Offset(centerX, HELD + 200f), Offset(centerX, HELD), endVelocity = 2_000f)
        }
        composeRule.mainClock.advanceTimeBy(50)
        val released = robot.copy()!!.top()
        composeRule.mainClock.advanceTimeBy(100)
        val flung = robot.copy()!!.top()
        assertTrue("$released, then $flung", flung < released - 20f)
    }

    @Test
    fun `nothing that comes on screen counts as seen before the menu is gone`() {
        open(top = MIDDLE, state = TallMessages.channel.withNewest(NEWEST))
        val before = visible()

        repeat(SWIPES) { drag(by = -300f) }
        assertEquals("Under the menu", before, visible())

        close()
        val seen = visible().drop(before.size).map { it.messageIds }
        assertEquals("After it", listOf(setOf(TallMessages.POST, NEWEST.id)), seen)
    }

    @Test
    fun `a drag under the menu counts as one of the list, so the pinned messages bar follows the screen again`() {
        open(top = MIDDLE)
        assertEquals(0, robot.events.count { it is PinnedEvent.ListDragged })

        drag(by = -200f)

        assertEquals(1, robot.events.count { it is PinnedEvent.ListDragged })
    }

    private fun open(
        top: Float,
        at: Float = HELD,
        state: ChatUiState = TallMessages.channel,
    ) {
        robot.setScreen(state)
        robot.scrollTopTo(top)
        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, at)) }
        composeRule.waitForIdle()
    }

    private fun close() {
        robot.tapBeside()
        composeRule.waitForIdle()
        assertNull(robot.copy())
    }

    /** Closes the menu, and checks that the copy's text stays where it is and the list's is there after it. */
    private fun assertStaysWhileClosing(close: () -> Unit = robot::tapBeside) {
        val scrolled = robot.copy()!!.top()
        composeRule.mainClock.autoAdvance = false

        close()
        val closing = robot.frames()

        val places = closing.mapNotNull { it.text }
        assertTrue("$scrolled: $places", places.all { it == scrolled })
        assertNull(closing.last().text)
        assertEquals(scrolled, robot.rowTop() + BUBBLE_PADDING, 1f)
        assertTrue("It ends over its original", closing[closing.size - 2].image.sameAs(closing.last().image))
    }

    /** Closes the menu, and checks that the copy goes straight back to its row, still at [top]. */
    private fun assertReturnsTo(top: Float) {
        composeRule.mainClock.autoAdvance = false

        robot.tapBeside()
        val closing = robot.frames()

        val away = closing.mapNotNull { it.text }.map { abs(it - top - BUBBLE_PADDING) }
        assertTrue("Straight back: $away", away.zipWithNext().all { (one, next) -> next <= one + 1f })
        assertEquals(0f, away.last(), 1f)
        assertEquals(top, robot.rowTop(), 1f)
        assertTrue("It ends over its original", closing[closing.size - 2].image.sameAs(closing.last().image))
    }

    private fun visible() = robot.events.filterIsInstance<ChatEvent.MessagesVisible>()

    /** Drags the copy by [by], without a fling. */
    private fun drag(by: Float) {
        composeRule.onRoot().performTouchInput {
            drag(Offset(centerX, if (by > 0) HELD - 100f else HELD + 100f), by)
        }
        composeRule.waitForIdle()
    }

    private fun TouchInjectionScope.drag(
        from: Offset,
        by: Float,
    ) {
        down(from)
        repeat(DRAG_STEPS) { moveBy(Offset(0f, by / DRAG_STEPS)) }
        advanceEventTime(1_000)
        up()
    }

    private companion object {
        /** Where the message's top is, with its middle on screen. */
        const val MIDDLE = -800f

        /** The same, with its start in the middle of the window. */
        const val START = 400f

        /** Where it is held: over its text, or where the menu goes. */
        const val HELD = 300f
        const val LOW = 800f

        val NEWEST = ChatPreviewData.bubble(id = 41, "Hello", time = "9:31 AM")
        const val BUBBLE_PADDING = 8f
        const val SWIPES = 8
        const val DRAG_STEPS = 10
    }
}
