package dev.kyralabs.pingogram.feature.chat.ui

import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * Actions that join a message's open menu late ([rememberLateActions]): they grow in, the menu and the message moving
 * with them frame by frame, and a finger already on another action triggers that one or none.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class LateActionsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private var state by mutableStateOf(ChatPreviewData.privateChat)

    /** Opens the menu of the message with [text], showing [FIRST], and stops the clock there. */
    private fun openMenu(
        text: String,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides layoutDirection,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    ChatScreen(state = state, onEvent = ::onEvent, onBack = {})
                }
            }
        }
        composeRule.holdBubble(text)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun onEvent(event: ChatEvent) {
        events += event
        if (event is ChatEvent.ShowMessageActions) {
            val sheet = ChatPreviewData.ownMessageActions.copy(messageId = event.messageId, actions = FIRST)
            state = state.copy(messageActions = sheet)
        }
    }

    /** [action] joins after "Copy". */
    private fun join(action: MessageAction) {
        val sheet = checkNotNull(state.messageActions)
        val actions = sheet.actions.toMutableList().apply { add(indexOf(MessageAction.Copy) + 1, action) }
        state = state.copy(messageActions = sheet.copy(actions = actions.toImmutableList()))
    }

    private fun bounds(action: MessageAction): Rect {
        val label = composeRule.activity.getString(action.label)
        return composeRule.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode().place()
    }

    private fun SemanticsNode.place() = Rect(positionInRoot, size.toSize())

    /** Where [FIRST]'s actions and the lifted message are in each frame from now on, until nothing moves any more. */
    private fun frames(): List<List<Rect>> {
        val frames = mutableListOf(places())
        while (frames.size < AT_REST || frames.takeLast(AT_REST).distinct().size > 1) {
            check(frames.size < MOST_FRAMES) { "Still moving" }
            composeRule.mainClock.advanceTimeByFrame()
            frames += places()
        }
        return frames
    }

    private fun places(): List<Rect> {
        val lifted = composeRule.onAllNodesWithTag(LIFTED_MESSAGE_TAG, useUnmergedTree = true).fetchSemanticsNodes()
        return FIRST.map { bounds(it) } + lifted.map { it.place() }
    }

    /** The farthest any edge goes in one of [this] frames. */
    private fun List<List<Rect>>.largestStep(): Float =
        zipWithNext { before, after -> before.zip(after) { a, b -> a.distanceTo(b) }.max() }.max()

    /** The farthest any edge goes in the last of [this] frames that moves anything. */
    private fun List<List<Rect>>.lastStep(): Float =
        zipWithNext { before, after -> before.zip(after) { a, b -> a.distanceTo(b) }.max() }.last { it > 0f }

    private fun Rect.distanceTo(other: Rect) =
        maxOf(abs(left - other.left), abs(top - other.top), abs(right - other.right), abs(bottom - other.bottom))

    @Test
    fun `where the menu has no room below, the message moves up with it, never in a single frame`() {
        openMenu(LAST)
        val height = bounds(MessageAction.Copy).height

        join(MessageAction.Translate)
        val frames = frames()

        val (first, last) = frames.first() to frames.last()
        assertEquals("The message made room", first.last().top - height, last.last().top, 1f)
        assertEquals("The last action stayed", first[FIRST.lastIndex].top, last[FIRST.lastIndex].top, 1f)
        assertTrue("Moved ${frames.largestStep()} in a frame", frames.largestStep() < height / STEPS)
        assertEquals(height, bounds(MessageAction.Translate).height, 0f)
    }

    @Test
    fun `where the menu has room, it grows down and leaves the message where it is`() {
        openMenu(HIGH_UP)
        val height = bounds(MessageAction.Copy).height

        join(MessageAction.Translate)
        val frames = frames()

        val (first, last) = frames.first() to frames.last()
        assertEquals("The message stayed", first.last(), last.last())
        assertEquals(first[FIRST.lastIndex].top + height, last[FIRST.lastIndex].top, 1f)
        assertTrue("Moved ${frames.largestStep()} in a frame", frames.largestStep() < height / STEPS)
    }

    @Test
    fun `a wider late action widens the menu with it, its label on one line throughout`() = widens(LayoutDirection.Ltr)

    @Test
    fun `a wider late action widens the menu in right-to-left too`() = widens(LayoutDirection.Rtl)

    @Test
    fun `a wider late action widens the menu at font scale 200 percent too`() =
        widens(LayoutDirection.Ltr, LAST, fontScale = 2f)

    private fun widens(
        layoutDirection: LayoutDirection,
        text: String = HIGH_UP,
        fontScale: Float = 1f,
    ) {
        openMenu(text, layoutDirection, fontScale)
        val before = bounds(MessageAction.Copy)

        join(MessageAction.AddToCalendar)
        val frames = frames()

        val after = bounds(MessageAction.Copy)
        val wider = after.width - before.width
        assertTrue("Wider by $wider", wider > 0f)
        assertTrue("Moved ${frames.largestStep()} in a frame", frames.largestStep() < before.height / STEPS)
        assertEquals("Came to rest without a step", 0f, frames.lastStep(), 1f)
        assertEquals(after.size, bounds(MessageAction.AddToCalendar).size)
    }

    @Test
    fun `the bottom sheet a screen reader gets grows up with it, never in a single frame`() {
        val manager = composeRule.activity.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        openMenu(LAST)
        val height = bounds(MessageAction.Copy).height

        join(MessageAction.Translate)
        val frames = frames()

        val (first, last) = frames.first() to frames.last()
        assertEquals("The actions above made room", first[0].top - height, last[0].top, 1f)
        assertEquals("The last action stayed", first[FIRST.lastIndex].top, last[FIRST.lastIndex].top, 1f)
        assertTrue("Moved ${frames.largestStep()} in a frame", frames.largestStep() < height / STEPS)
    }

    @Test
    fun `a finger on an action as another joins above it never triggers that one`() {
        openMenu(HIGH_UP)
        val pressed = MessageAction.Forward
        val menu = checkNotNull(state.messageActions)

        composeRule.onNodeWithTag("message_action_${pressed.name}").performTouchInput { down(center) }
        join(MessageAction.Translate)
        frames()
        composeRule.onNodeWithTag("message_action_${pressed.name}").performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        val others = FIRST + MessageAction.Translate - pressed
        assertEquals(emptyList<MessageAction>(), others.filter { it.eventFor(menu) in events })
    }

    @Test
    fun `a tap on a late action that has grown in does what it says`() {
        openMenu(HIGH_UP)
        join(MessageAction.Translate)
        composeRule.mainClock.autoAdvance = true

        composeRule.onNodeWithTag("message_action_Translate").performTouchInput { click() }
        composeRule.waitForIdle()

        assertEquals(MessageAction.Translate.eventFor(checkNotNull(state.messageActions)), events.last())
    }

    private companion object {
        val FIRST =
            persistentListOf(MessageAction.Reply, MessageAction.Copy, MessageAction.Forward, MessageAction.Delete)
        const val LAST = "See you there!"
        const val HIGH_UP = "Thanks, that helps a lot!"

        /** No frame moves anything by more than this part of an action's height. */
        const val STEPS = 4
        const val AT_REST = 10
        const val MOST_FRAMES = 200
    }
}
