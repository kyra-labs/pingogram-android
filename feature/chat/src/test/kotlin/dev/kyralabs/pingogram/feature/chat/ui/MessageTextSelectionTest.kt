package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.selection.LocalTextClassifierCoroutineContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.component.scrollingListState
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Selecting a message's text in the list ([MessageTextSelection]): holding a word selects it where it is, and a tap or
 * back ends that and does nothing else.
 */
@RunWith(RobolectricTestRunner::class)
// Selecting shows the platform magnifier, whose window Robolectric cannot draw.
@Config(qualifiers = COMPACT, shadows = [NoMagnifier::class])
class MessageTextSelectionTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private val toolbar = RecordingMenuProvider()
    private val listState: LazyListState = scrollingListState()
    private val lift = MessageLiftState(showsPartMenus = true)
    private val selected: List<String> get() =
        lift.textSelection.state.selectedTexts
            .map { it.text }

    private var newest by mutableStateOf(MESSAGES)
    private var canBeSaved by mutableStateOf(true)
    private var canReply by mutableStateOf(true)
    private var heldText by mutableStateOf("Message $HELD, short")
    private var privacyScreen by mutableStateOf(false)

    @Test
    fun `holding a word selects it, and neither the text nor anything else moves`() {
        setConversation()
        val before = (HELD - 1..HELD + 1).map(::row) + text(HELD)

        holdWord(HELD)

        assertEquals(listOf("Message"), selected)
        assertEquals(before, (HELD - 1..HELD + 1).map(::row) + text(HELD))
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `right to left, holding a word selects it too`() {
        setConversation(direction = LayoutDirection.Rtl)

        holdWord(HELD)

        assertEquals(listOf("Message"), selected)
    }

    @Test
    fun `holding a word of another message selects that one instead`() {
        setConversation()

        holdWord(HELD)
        holdWord(HELD - 1)

        assertEquals(listOf("Message"), selected)
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `a tap ends the selection and opens nothing, and the next one opens the actions again`() {
        setConversation()
        holdWord(HELD)

        tap(HELD - 1)
        assertFalse(lift.textSelection.isActive)
        assertEquals(emptyList<ChatEvent>(), events)
        tap(HELD - 1)

        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(HELD - 1L)), events)
    }

    @Test
    fun `back ends the selection and keeps the conversation`() {
        setConversation()
        holdWord(HELD)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertFalse(lift.textSelection.isActive)
        assertFalse(composeRule.activity.isFinishing)
    }

    @Test
    fun `scrolling far away and a new message keep the selection`() {
        setConversation()
        holdWord(HELD)

        composeRule.runOnIdle { runBlocking { listState.scrollToItem(MESSAGES - 1) } }
        composeRule.waitForIdle()
        newest++
        composeRule.waitForIdle()

        assertEquals(listOf("Message"), selected)
        assertTrue(lift.textSelection.isActive)
    }

    @Test
    fun `where the user cannot reply, the toolbar copies and does not quote`() {
        canReply = false
        setConversation()

        holdWord(HELD)

        assertTrue(composeRule.activity.getString(android.R.string.copy) in toolbar.labels)
        assertFalse(composeRule.activity.getString(R.string.quote_action) in toolbar.labels)
    }

    @Test
    fun `quoting from the toolbar quotes what is selected and ends the selection`() {
        setConversation()
        holdWord(HELD)

        composeRule.runOnUiThread { toolbar.click(composeRule.activity.getString(R.string.quote_action)) }
        composeRule.waitForIdle()

        assertEquals(listOf<ChatEvent>(ReplyEvent.Quote(HELD.toLong(), listOf("Message"), at = 0)), events)
        assertFalse(lift.textSelection.isActive)
    }

    @Test
    fun `quoting the second of two equal words says where it was held, also once more of the text is selected`() {
        heldText = "Message $HELD, go on, go on"
        setConversation()

        val last = text(HELD).let { Offset(it.right - INSET, it.center.y) }
        root().performTouchInput { longClick(last) }
        composeRule.waitForIdle()
        // As dragging the first handle back over "go" does.
        val words = TextRange(heldText.lastIndexOf("go"), heldText.length)
        composeRule.runOnIdle { lift.textSelection.state.select(words) }
        composeRule.runOnUiThread { toolbar.click(composeRule.activity.getString(R.string.quote_action)) }
        composeRule.waitForIdle()

        val on = heldText.lastIndexOf("on")
        assertEquals(listOf<ChatEvent>(ReplyEvent.Quote(HELD.toLong(), listOf("go on"), at = on)), events)
    }

    @Test
    fun `where the text may not be copied, holding it opens the actions`() {
        canBeSaved = false
        setConversation()

        holdWord(HELD)

        assertFalse(lift.textSelection.isActive)
        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(HELD.toLong())), events)
    }

    @Test
    fun `holding the bubble beside the text opens the actions and ends the selection`() {
        setConversation()
        holdWord(HELD)

        val at = text(HELD).let { Offset(it.center.x, it.bottom + 2f) }
        root().performTouchInput { longClick(at) }
        composeRule.waitForIdle()

        assertFalse(lift.textSelection.isActive)
        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(HELD.toLong())), events)
    }

    @Test
    fun `editing the message while its text is selected ends the selection, and the next tap opens the actions`() {
        setConversation()
        holdWord(HELD)

        composeRule.runOnIdle { heldText = "Hi" }

        assertEndedForTheNextTap()
    }

    @Test
    fun `the privacy screen coming on ends the selection, which doesn't come back with the text`() {
        setConversation()
        holdWord(HELD)

        composeRule.runOnIdle { privacyScreen = true }
        composeRule.waitForIdle()
        assertFalse(lift.textSelection.isActive)
        composeRule.runOnIdle { privacyScreen = false }

        assertEndedForTheNextTap()
    }

    @Test
    fun `the message field taking the focus ends the selection`() {
        setConversation()
        holdWord(HELD)

        composeRule.onNode(hasSetTextAction()).performTouchInput { click() }
        composeRule.waitForIdle()

        composeRule.onNode(hasSetTextAction()).assertIsFocused()
        assertEndedForTheNextTap()
    }

    @Test
    fun `where nothing can be selected, the selection ends by itself`() {
        val selection = MessageTextSelection().apply { select(PressedPart.Text(TextLayoutHolder(), TextRange(0, 1))) }

        // No text in a container: selecting does nothing.
        composeRule.setContent { LaunchedEffect(Unit) { selection.follow(selection.state) } }
        composeRule.waitForIdle()

        assertFalse(selection.isActive)
    }

    private fun assertEndedForTheNextTap() {
        composeRule.waitForIdle()
        assertFalse(lift.textSelection.isActive)
        tap(HELD - 1)
        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(HELD - 1L)), events)
    }

    @Test
    fun `a finger that holds a word and moves on selects whole words, and a mouse what it drags over`() {
        setConversation()
        val text = text(HELD)
        val end = Offset(text.right - INSET, text.center.y)

        root().performTouchInput { down(Offset(text.left + INSET, text.center.y)) }
        composeRule.mainClock.advanceTimeBy(HOLD_MILLIS)
        root().performTouchInput {
            moveTo(end)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf("Message $HELD, short"), selected)

        tap(HELD - 1)
        root().performMouseInput {
            moveTo(Offset(text.left, text.center.y))
            press()
            moveTo(text.center)
            release()
        }
        composeRule.waitForIdle()
        val dragged = selected.single()
        assertTrue(dragged, "Message $HELD, short".startsWith(dragged) && !dragged.endsWith("short"))
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `sliding back past the held word keeps it and selects the words before it instead of those after it`() {
        heldText = "Message $HELD, one two three"
        setConversation()
        val text = text(HELD)

        val seen = slide(from = 0.7f, text, 1f, 0.5f)

        assertEquals(listOf("two three", "one two"), seen)
    }

    @Test
    fun `right to left, a finger that holds a word and moves on selects the words on its way`() {
        heldText = "שלום לכולם כאן"
        setConversation(direction = LayoutDirection.Rtl)

        val seen = slide(from = 1f, text(HELD), 0f)

        assertEquals(listOf(heldText), seen)
    }

    @Test
    fun `a mouse press that ends before the next letter selects nothing, and the next click opens the actions`() {
        setConversation()
        val text = text(HELD)
        val start = Offset(text.left, text.center.y)

        root().performMouseInput {
            moveTo(start)
            press()
            moveTo(start + Offset(SAME_LETTER, 0f))
            release()
        }
        composeRule.waitForIdle()

        assertEndedForTheNextTap()
    }

    /** Holds [text] at [from] of its width, then moves to each of [stops]: what is selected at each. */
    private fun slide(
        from: Float,
        text: Rect,
        vararg stops: Float,
    ): List<String> {
        fun at(part: Float) = Offset(text.left + INSET + (text.width - 2 * INSET) * part, text.center.y)
        root().performTouchInput { down(at(from)) }
        composeRule.mainClock.advanceTimeBy(HOLD_MILLIS)
        val seen =
            stops.map { stop ->
                root().performTouchInput { moveTo(at(stop)) }
                composeRule.waitForIdle()
                selected.single()
            }
        root().performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(emptyList<ChatEvent>(), events)
        return seen
    }

    @Test
    fun `a handle dragged under the bars at the end of the list scrolls it`() {
        setConversation(TallMessages.privateChat.copy(shortcuts = MessageShortcuts(canCopy = true)))
        val list = composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).fetchSemanticsNode().boundsInRoot
        root().performTouchInput { longClick(list.center) }
        composeRule.waitForIdle()
        val before = listState.firstVisibleItemScrollOffset

        // Down to where the composer covers the list, but still inside it.
        val way = list.height / 2 - INSIDE
        composeRule.onAllNodes(isSelectionHandle).onLast().performTouchInput {
            down(center)
            repeat(DRAG_STEPS) { moveBy(Offset(0f, way / DRAG_STEPS)) }
            up()
        }
        composeRule.waitForIdle()

        assertTrue(listState.firstVisibleItemScrollOffset < before)
        assertTrue(lift.textSelection.isActive)
    }

    private fun setConversation(
        conversation: ChatUiState? = null,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalTextContextMenuToolbarProvider provides toolbar,
                // As in RepliesScreenTest: the toolbar waits for the selected text to be classified.
                LocalTextClassifierCoroutineContext provides EmptyCoroutineContext,
                LocalPrivacyScreen provides privacyScreen,
            ) {
                PingogramTheme(dynamicColor = false) {
                    val textOf = { id: Int -> if (id == HELD) heldText else "Message $id, short" }
                    ChatScreen(
                        state =
                            conversation ?: plainConversation(newest, canBeSaved, canReply) {
                                if (it == HELD) heldText else "Message $it, short"
                            },
                        onEvent = { if (it is ChatEvent.ShowMessageActions || it is ReplyEvent.Quote) events += it },
                        onBack = {},
                        listState = listState,
                        lift = lift,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** The conversation's window: the selection's handles are in windows of their own. */
    private fun root() = composeRule.onAllNodes(isRoot()).onFirst()

    private fun row(id: Int): Rect =
        composeRule
            .onNode(hasContentDescription("Message $id,", substring = true))
            .fetchSemanticsNode()
            .boundsInRoot

    /** Where message [id]'s text is, in the window. */
    private fun text(id: Int): Rect =
        composeRule
            .onNode(hasText(if (id == HELD) heldText else "Message $id,", substring = true), useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    /** Holds the first word of message [id]. */
    private fun holdWord(id: Int) {
        val at = text(id).let { Offset(it.left + INSET, it.center.y) }
        root().performTouchInput { longClick(at) }
        composeRule.waitForIdle()
    }

    private fun tap(id: Int) {
        val at = text(id).center
        root().performTouchInput { click(at) }
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_MILLIS)
        composeRule.waitForIdle()
    }

    private companion object {
        const val MESSAGES = 60

        /** A message in the middle of the screen. */
        const val HELD = 55
        const val INSET = 4f

        /** A mouse's move that stays before the middle of a letter. */
        const val SAME_LETTER = 2f
        const val HOLD_MILLIS = 600L
        const val DRAG_STEPS = 20
        const val INSIDE = 120f

        /** The platform's selection handles, which foundation marks for its own tests. */
        val isSelectionHandle =
            SemanticsMatcher("is a handle") { node -> node.config.any { it.key.name == "SelectionHandleInfo" } }
        const val DOUBLE_TAP_MILLIS = 400L
    }
}
