package dev.kyralabs.pingogram.feature.chat.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.kyralabs.pingogram.core.ui.component.scrollingListState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageContent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPagePreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ScheduledPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledActionsBottomSheet
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledContent
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledMessagesScreen
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A message whose actions open from the bottom stays in view above their sheet ([keepsMessageAboveSheet]): the messages
 * move up with it only as far as that takes, without a jump, and come to rest where they were.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class MessageAboveSheetTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val listState: LazyListState = scrollingListState()
    private val seen = mutableListOf<ChatEvent.MessagesVisible>()

    /** Opens every message's actions in their sheet, whatever the window's height. */
    private val lift =
        MessageLiftState(
            window =
                object : WindowInfo {
                    override val isWindowFocused = true
                    override val containerSize = IntSize.Zero
                },
            minWindowHeight = 1,
            showsPartMenus = true,
        )
    private var state by mutableStateOf(conversation())
    private var actions = ChatPreviewData.incomingMessageActions

    @Test
    fun `a message the sheet would cover stands above it, and the list neither scrolls nor reads anything`() {
        setConversation()
        val rest = row(MESSAGES)
        val other = bounds(hasTestTag(TOP_BARS_TEST_TAG))
        val before = seen.toList()

        open(MESSAGES)

        assertEquals(sheetTop() - GAP, row(MESSAGES).bottom, 1f)
        assertEquals(0, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)
        assertEquals(before, seen)
        assertEquals(other, bounds(hasTestTag(TOP_BARS_TEST_TAG)))

        val closing = dismiss(MESSAGES)
        assertSmooth(closing)
        assertEquals(rest, closing.last().row)
        assertEquals(before, seen)
    }

    @Test
    fun `a message that the sheet leaves in view stays where it is`() {
        setConversation()
        val rest = row(HIGH)

        press(HIGH)
        val frames = frames(HIGH)

        assertTrue(rest.bottom < sheetTop() - GAP)
        assertEquals(setOf(rest), frames.map { it.row }.toSet())
    }

    @Test
    fun `of a tall message the pressed line stays in view, and the end of the list never shows above the sheet`() {
        state = conversation(newest = LONG)
        setConversation()
        val top = bounds(hasTestTag(TOP_BARS_TEST_TAG)).bottom
        val end = row(MESSAGES).bottom
        // On under the message field, and out of the list.
        scrollBack(LINES)
        val rest = row(MESSAGES)
        for (y in listOf(top + 1, (top + end) / 2, end - 1)) {
            press(MESSAGES, y)
            val frames = frames(MESSAGES)

            assertSmooth(frames)
            val pressed = y + frames.last().row.top - rest.top
            assertTrue("$y: $pressed in $top..${sheetTop()}", pressed in top..sheetTop())
            frames.forEach { assertTrue("$y: $it", it.listEnd >= it.sheet - 1) }
            assertEquals(rest, dismiss(MESSAGES).last().row)
        }
    }

    @Test
    fun `without a press, as from a badge, the middle of what shows of a tall message stays in view`() {
        state = conversation(newest = LONG)
        setConversation()
        val end = row(MESSAGES).bottom
        scrollBack(LINES)
        press(MESSAGES, end - 1)
        val pressed = frames(MESSAGES).last()
        dismiss(MESSAGES)

        state = state.copy(messageActions = actions.copy(messageId = MESSAGES.toLong(), showsPicker = true))
        val opened = frames(MESSAGES).last()

        assertTrue("$pressed, $opened", opened.listEnd - LINES > pressed.listEnd)
    }

    @Test
    fun `the messages come down with the closing keyboard and up with the sheet in one movement`() {
        setConversation()
        keyboard(KEYBOARD)
        val up = row(MESSAGES).bottom

        press(MESSAGES)
        // The keyboard goes as the sheet's window takes the focus.
        val frames = frames(MESSAGES) { keyboard(KEYBOARD - closed(it)) }

        assertEquals(sheetTop() - GAP, row(MESSAGES).bottom, 1f)
        frames.forEachIndexed { at, now ->
            assertEquals("Frame $at", min(up + closed(at), now.sheet - GAP), now.row.bottom, 1f)
        }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-mdpi")
    fun `the messages never jump as the reactions picker grows the sheet over all of a short window`() {
        actions = actions.copy(actions = persistentListOf(MessageAction.Reply, MessageAction.Copy))
        setConversation()
        press(MESSAGES)
        val opening = frames(MESSAGES)
        assertSmooth(opening)

        state = state.copy(messageActions = state.messageActions?.copy(showsPicker = true))
        val growing = frames(MESSAGES)

        assertTrue("The sheet grew", growing.last().sheet < opening.last().sheet)
        assertSmooth(growing)
    }

    @Test
    fun `a message that gets too long for the room or is deleted moves the messages on a spring, not at once`() {
        setConversation()
        open(MESSAGES)

        assertGlides { it.copy(content = conversation(newest = LONGER).content) }
        assertTrue(row(MESSAGES).bottom > sheetTop())

        assertGlides { it.copy(content = conversation(messages = MESSAGES - 1).content) }
        assertEquals(composeRule.activity.window.decorView.height, listEnd().toInt())
    }

    @Test
    fun `on the page of pinned messages a message stands above the sheet too`() {
        val pins = PinnedPagePreviewData.content
        val newest = (pins.content as PinnedPageContent.Content).items.filterIsInstance<ChatItem.Bubble>().first()
        var actions by mutableStateOf<MessageActionsSheet?>(null)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(pins, {}, onBack = {}, listState = listState, actions = actions, lift = lift)
            }
        }
        composeRule.waitForIdle()

        actions = ChatPreviewData.incomingMessageActions.copy(messageId = newest.id)
        composeRule.waitForIdle()

        assertEquals(sheetTop() - GAP, newestRowBottom(), 1f)
    }

    @Test
    fun `on the page of scheduled messages a message stands above the sheet too`() {
        val messages = ScheduledPreviewData.content
        val items = (messages.content as ScheduledContent.Content).items
        val newest = items.filterIsInstance<ChatItem.Bubble>().first()
        var isOpen by mutableStateOf(false)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ScheduledMessagesScreen(messages, onEvent = {}, onBack = {}, listState = listState, lift = lift)
                if (isOpen) {
                    val sheet = ScheduledPreviewData.actions.copy(messageId = newest.id)
                    ScheduledActionsBottomSheet(sheet, onEvent = {}, lift, items)
                }
            }
        }
        composeRule.waitForIdle()

        isOpen = true
        composeRule.waitForIdle()

        assertEquals(sheetTop() - GAP, newestRowBottom(), 1f)
    }

    /** The bottom edge of the newest message, which rests at the end of its page's list. */
    private fun newestRowBottom(): Float {
        val newest = listState.layoutInfo.visibleItemsInfo.first()
        val scrolls = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        val list = bounds(scrolls and !hasAnyAncestor(isDialog()))
        return list.top + listState.layoutInfo.topOf(newest) + newest.size
    }

    private fun conversation(
        messages: Int = MESSAGES,
        newest: String = "Hello",
    ): ChatUiState = plainConversation(messages) { "Message $it, ${if (it == MESSAGES) newest else "short"}" }

    private fun setConversation() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatScreen(state, ::onEvent, onBack = {}, listState = listState, lift = lift)
            }
        }
        composeRule.waitForIdle()
    }

    private fun scrollBack(by: Float) {
        composeRule.onNode(hasTestTag(MESSAGE_LIST_TEST_TAG)).performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, by)
        }
        composeRule.waitForIdle()
    }

    private fun onEvent(event: ChatEvent) {
        if (event is ChatEvent.MessagesVisible) seen += event
        if (event is ChatEvent.ShowMessageActions) {
            state = state.copy(messageActions = actions.copy(messageId = event.messageId))
        }
        if (event == ChatEvent.DismissMessageActions) state = state.copy(messageActions = null)
    }

    private fun open(id: Int) {
        press(id)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    /** Closes the actions as a screen reader does, which moves the sheet as back does; each frame of it ([frames]). */
    private fun dismiss(id: Int): List<Frame> {
        composeRule.mainClock.autoAdvance = false
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss) and hasAnyAncestor(isDialog()))
            .onFirst()
            .performSemanticsAction(SemanticsActions.Dismiss)
        val frames = frames(id)
        composeRule.onNode(isDialog()).assertDoesNotExist()
        return frames
    }

    /** Taps message [id] at the height [y] of the window, which asks for its actions, and stops the clock there. */
    private fun press(
        id: Int,
        y: Float = row(id).center.y,
    ) {
        val text = hasText("Message $id,", substring = true)
        val at = Offset(bounds(text, useUnmergedTree = true).center.x, y)
        composeRule.mainClock.autoAdvance = false
        composeRule.onAllNodes(isRoot()).onFirst().performTouchInput { click(at) }
    }

    /** Each frame until all is at rest, [before] called ahead of each with its number. */
    private fun frames(
        id: Int,
        before: (frame: Int) -> Unit = {},
    ): List<Frame> {
        composeRule.mainClock.autoAdvance = false
        return List(FRAMES) {
            before(it)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            Frame(sheetTop(), row(id), listEnd())
        }
    }

    /** The messages move no further in a frame than the sheet does, or did in the last one while it is laid out. */
    private fun assertSmooth(frames: List<Frame>) =
        frames.windowed(3).forEach { (first, last, now) ->
            val sheet = max(abs(last.sheet - first.sheet), abs(now.sheet - last.sheet))
            assertTrue("$first, $last, $now", abs(now.row.top - last.row.top) <= sheet + 1)
        }

    /** The messages get to their new place bit by bit once the screen shows the [change]. */
    private fun assertGlides(change: (ChatUiState) -> ChatUiState) {
        val start = listEnd()
        composeRule.mainClock.autoAdvance = false
        state = change(state)
        val ends = listOf(start) + frames(MESSAGES - 1).map { it.listEnd }
        val steps = ends.zipWithNext { before, after -> abs(after - before) }
        assertTrue("$ends", abs(ends.last() - start) > GAP && steps.max() < abs(ends.last() - start) / 2)
    }

    /** The keyboard [height] pixels high, as Android tells the window. */
    private fun keyboard(height: Int) {
        val insets =
            WindowInsetsCompat
                .Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                .build()
        composeRule.runOnUiThread {
            val content = composeRule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            ViewCompat.dispatchApplyWindowInsets(content, insets)
        }
        composeRule.waitForIdle()
    }

    /** How far the keyboard has closed in [frame]. */
    private fun closed(frame: Int): Int = KEYBOARD * min(frame, KEYBOARD_FRAMES) / KEYBOARD_FRAMES

    /** The top edge of the actions' sheet; the window's end while there is none. */
    private fun sheetTop(): Float =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and hasAnyAncestor(isDialog()))
            .fetchSemanticsNodes()
            .minOfOrNull {
                it.layoutInfo.coordinates
                    .positionInWindow()
                    .y
            }
            ?: composeRule.activity.window.decorView.height
                .toFloat()

    /** The list's lower edge, which moves with the messages. */
    private fun listEnd(): Float = bounds(hasTestTag(MESSAGE_LIST_TEST_TAG)).bottom

    private fun row(id: Int): Rect = bounds(hasContentDescription("Message $id,", substring = true))

    /** Where the node of [matcher] is in the window, whatever covers it. */
    private fun bounds(
        matcher: SemanticsMatcher,
        useUnmergedTree: Boolean = false,
    ): Rect =
        composeRule
            .onNode(matcher, useUnmergedTree)
            .fetchSemanticsNode()
            .layoutInfo.coordinates
            .run { Rect(positionInWindow(), size.toSize()) }

    private data class Frame(
        val sheet: Float,
        val row: Rect,
        val listEnd: Float,
    )

    private companion object {
        const val MESSAGES = 60

        /** A message near the top of the window. */
        const val HIGH = 48
        val LONG = (1..450).joinToString(" ") { "word$it" }
        val LONGER = (1..70).joinToString(" ") { "word$it" }

        /** A few lines of text. */
        const val LINES = 200f

        /** `spacing.small` at one pixel to a dp. */
        const val GAP = 8f
        const val KEYBOARD = 300
        const val KEYBOARD_FRAMES = 12
        const val FRAMES = 60
    }
}
