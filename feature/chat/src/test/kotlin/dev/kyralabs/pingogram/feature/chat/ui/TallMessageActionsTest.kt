package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.selection.LocalTextClassifierCoroutineContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.TallMessageRobot.Companion.top
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.PinnedPreviewData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.coroutines.EmptyCoroutineContext

/**
 * What the user does with the menu of a message three screens tall (`docs/DESIGN_SYSTEM.md` §6 "Message actions"):
 * scrolling and selecting its copy, leaving it scrolled and with the back gesture, and what the menu gets of a small
 * window; how it moves is in [TallMessageMenuTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
@OptIn(ExperimentalFoundationApi::class, ExperimentalTestApi::class) // ComposeFoundationFlags, the keyboard's input
class TallMessageActionsTest {
    /** The system's animator duration scale, as Compose applies it to every animation; 0 turns them off. */
    private val durationScale =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = durationScale)

    private val robot by lazy { TallMessageRobot(composeRule) }

    private var newContextMenu = true

    @Before
    fun useNewContextMenu() {
        // The context menu Pingogram adds "Quote" to, whose provider the test can see.
        newContextMenu = ComposeFoundationFlags.isNewContextMenuEnabled
        ComposeFoundationFlags.isNewContextMenuEnabled = true
    }

    @After
    fun restoreFlags() {
        ComposeFoundationFlags.isNewContextMenuEnabled = newContextMenu
    }

    @Test
    fun `the copy scrolls in its room, to the message's first line and to its last`() {
        openInTheMiddle()
        val room = bounds(LIFTED_MESSAGE_TAG)
        val lifted = robot.copy()!!.top()

        drag(by = 100f)
        assertEquals(lifted + 100f - slop(), robot.copy()!!.top(), 1f)

        repeat(SWIPES) { drag(by = room.height * 0.8f) }
        assertEquals("The first line", room.top, robot.copy()!!.top(), BUBBLE_PADDING)

        repeat(2 * SWIPES) { drag(by = -room.height * 0.8f) }
        val end = robot.copy()!!.run { top() + layoutInfo.height }
        assertTrue("The last line at $end in $room", end in room.top..room.bottom)
    }

    @Test
    fun `scrolled, it fades out where it is and never slides`() {
        openInTheMiddle()
        drag(by = -200f)
        val scrolled = robot.copy()!!.top()
        composeRule.mainClock.autoAdvance = false

        robot.tapBeside()
        val closing = robot.frames()

        assertEquals(setOf(scrolled), closing.mapNotNull { it.text }.toSet())
        assertNull(closing.last().text)
    }

    @Test
    // Selecting shows the platform magnifier, whose window Robolectric cannot draw.
    @Config(shadows = [NoMagnifier::class])
    fun `a second long press selects the word under it, which Quote quotes`() {
        val toolbar = RecordingMenuProvider()
        robot.setScreen { screen ->
            CompositionLocalProvider(
                LocalTextContextMenuToolbarProvider provides toolbar,
                // As in RepliesScreenTest: classified on the UI thread, which waitForIdle waits for.
                LocalTextClassifierCoroutineContext provides EmptyCoroutineContext,
                content = screen,
            )
        }
        robot.scrollTopTo(TOP)
        composeRule.onRoot().performTouchInput { longClick(Offset(HELD_X, HELD)) }
        composeRule.waitForIdle()
        val word = robot.wordAt(Offset(HELD_X, HELD))

        composeRule.onRoot().performTouchInput { longClick(Offset(HELD_X, HELD)) }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { toolbar.click(string(R.string.quote_action)) }
        composeRule.waitForIdle()

        val quote = robot.events.filterIsInstance<ReplyEvent.Quote>().single()
        assertEquals(TallMessages.POST, quote.messageId)
        assertEquals(listOf(word), quote.selected.filter { it.isNotBlank() })
    }

    @Test
    fun `without animations, the copy is in its room at once, and gone at once`() {
        durationScale.scaleFactor = 0f
        robot.setScreen()
        robot.scrollTopTo(TOP)
        robot.hold(HELD_LOW)

        val opening = robot.frames()

        val places = opening.map { it.text }.distinct()
        assertEquals("From the original to the room: $places", 2, places.size)
        robot.tapBeside()
        assertTrue(robot.frames().size <= AT_ONCE)
    }

    @Test
    fun `the back gesture shrinks it, and it still ends over the original`() {
        robot.setScreen()
        robot.scrollTopTo(TOP)
        val before = robot.image()
        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, HELD_LOW)) }
        composeRule.waitForIdle()
        val resting = robot.copy()!!.top()

        back { dispatchOnBackStarted(backEvent(progress = 0f)) }
        back { dispatchOnBackProgressed(backEvent(progress = 0.8f)) }
        composeRule.waitForIdle()
        assertNotEquals("Shrunk", resting, robot.copy()!!.top())

        composeRule.mainClock.autoAdvance = false
        back { onBackPressed() }
        val closing = robot.frames()

        val places = closing.mapNotNull { it.text }
        // Never further away again, but for the gesture's own bounce.
        val turnsBack = places.zipWithNext().any { (one, next) -> next < one - BUBBLE_PADDING }
        assertFalse("Straight back: $places", turnsBack)
        assertEquals(TOP, places.last(), BUBBLE_PADDING)
        assertTrue(closing.last().image.sameAs(before))
    }

    @Test
    fun `opened by a key, the copy keeps the middle of what the list showed`() {
        lateinit var inputModes: InputModeManager
        robot.setScreen { screen ->
            inputModes = LocalInputModeManager.current
            screen()
        }
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
        composeRule.onNodeWithContentDescription(TallMessages.START, substring = true).requestFocus()
        composeRule.waitForIdle()
        robot.scrollTopTo(TOP)

        composeRule.onRoot().performKeyInput { pressKey(Key.Menu) }
        composeRule.waitForIdle()

        val anchor = checkNotNull(robot.lift.anchor)
        assertNull(anchor.pressedAt)
        val moved = robot.copy()!!.top() - (anchor.bounds.top + BUBBLE_PADDING)
        val middle =
            anchor.row!!
                .viewport()!!
                .center.y + moved
        val room = bounds(LIFTED_MESSAGE_TAG)
        assertTrue("$middle in $room", middle in room.top + LINE - BUBBLE_PADDING..room.bottom - LINE + BUBBLE_PADDING)
    }

    @Test
    fun `the list shows messages between the bars over its top and the composer`() {
        robot.setScreen(TallMessages.privateChat.copy(pinnedBar = PinnedPreviewData.many))
        robot.scrollTopTo(TOP)

        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, HELD)) }
        composeRule.waitForIdle()

        val viewport =
            robot.lift.anchor
                ?.row
                ?.viewport()!!
        assertEquals(bounds(TOP_BARS_TEST_TAG).bottom, viewport.top, 1f)
        val list = bounds(MESSAGE_LIST_TEST_TAG)
        assertTrue("$viewport ends above the composer in $list", viewport.bottom < list.bottom - 48f)
        assertEquals(HELD, robot.lift.anchor?.pressedAt!!, 1f)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-mdpi")
    fun `on a small phone the whole menu shows, and a few lines of the message`() {
        robot.sheet = ChatPreviewData.incomingMessageActions
        robot.setScreen()
        robot.scrollTopTo(TOP)

        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, HELD)) }
        composeRule.waitForIdle()

        val scroll =
            composeRule
                .onNode(hasTestTag(MESSAGE_ACTIONS_TAG))
                .fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals("The menu does not scroll", 0f, scroll.maxValue(), 0f)
        val room = bounds(LIFTED_MESSAGE_TAG)
        assertTrue("$room", room.height >= 3 * LINE)
        composeRule.assertAccessible()
    }

    @Test
    fun `a message the privacy screen hides stays hidden, first over its original`() {
        robot.setScreen { screen -> CompositionLocalProvider(LocalPrivacyScreen provides true, content = screen) }
        val hidden = hasContentDescription(HIDDEN, substring = true)
        val original = robot.image()

        robot.hold(HELD)
        assertTrue(robot.image().sameAs(original))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // The list behind the menu is out of the tree, so this is the copy.
        composeRule.onNode(hasTestTag(LIFTED_MESSAGE_TAG)).assertExists()
        composeRule.onNode(hidden, useUnmergedTree = true).assertExists()
    }

    private fun openInTheMiddle() {
        robot.setScreen()
        robot.scrollTopTo(TOP)
        composeRule.onRoot().performTouchInput { longClick(Offset(centerX, HELD)) }
        composeRule.waitForIdle()
    }

    /** Drags the copy by [by], without a fling. */
    private fun drag(by: Float) {
        composeRule.onRoot().performTouchInput {
            val from = if (by > 0) Offset(centerX, HELD - 100f) else Offset(centerX, HELD + 200f)
            down(from)
            repeat(DRAG_STEPS) { moveBy(Offset(0f, by / DRAG_STEPS)) }
            advanceEventTime(1_000)
            up()
        }
        composeRule.waitForIdle()
    }

    private fun back(gesture: OnBackPressedDispatcher.() -> Unit) =
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.gesture() }

    private fun backEvent(progress: Float) = BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)

    private fun bounds(tag: String) =
        composeRule.onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

    private fun slop() =
        android.view.ViewConfiguration
            .get(composeRule.activity)
            .scaledTouchSlop
            .toFloat()

    private fun string(id: Int) = composeRule.activity.getString(id)

    private companion object {
        /** Where the message's top is scrolled to, and where it is held: high up, over its text, or low. */
        const val TOP = -800f
        const val HELD = 300f
        const val HELD_X = 60f
        const val HELD_LOW = 800f

        const val HIDDEN = "hidden by the privacy screen"
        const val LINE = 24
        const val BUBBLE_PADDING = 12f
        const val SWIPES = 6
        const val DRAG_STEPS = 10
        const val AT_ONCE = 4
    }
}
