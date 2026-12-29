package dev.kyralabs.pingogram.feature.chat.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.TallMessage.Span
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.abs

/** Holds [TallMessages] on the real chat screen and watches their menu frame by frame. */
internal class TallMessageRobot(
    private val composeRule: AndroidComposeTestRule<*, ComponentActivity>,
) {
    val lift = MessageLiftState()
    val events = mutableListOf<ChatEvent>()
    private var state by mutableStateOf(TallMessages.channel)

    /** The menu a long press opens: without reactions, so nothing but the message is above it. */
    var sheet = ChatPreviewData.incomingMessageActions.copy(reactions = persistentListOf(), picker = null)

    /** Whether the actions go as soon as the menu closes; the view model may take some frames. */
    var dismissesAtOnce = true

    fun setScreen(
        initial: ChatUiState = TallMessages.channel,
        themeMode: ThemeMode = ThemeMode.Light,
        lift: @Composable () -> MessageLiftState = { this.lift },
        around: @Composable (@Composable () -> Unit) -> Unit = { it() },
    ) {
        state = initial
        composeRule.setContent {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                around { ChatScreen(state, ::onEvent, onBack = {}, lift = lift()) }
            }
        }
        composeRule.waitForIdle()
    }

    /** Changes what the screen shows, as the view model would. */
    fun update(change: (ChatUiState) -> ChatUiState) {
        state = change(state)
        composeRule.waitForIdle()
    }

    private fun onEvent(event: ChatEvent) {
        events += event
        if (event is ChatEvent.ShowMessageActions) {
            state = state.copy(messageActions = sheet.copy(messageId = event.messageId))
        } else if ((event is ChatEvent.DismissMessageActions && dismissesAtOnce) || event is ReplyEvent.Quote) {
            state = state.copy(messageActions = null)
        }
    }

    /** Scrolls the list back until the message's top is at [y] in the window. */
    fun scrollTopTo(y: Float) {
        val by = y - rowTop()
        composeRule
            .onNode(hasTestTag(MESSAGE_LIST_TEST_TAG))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
        composeRule.waitForIdle()
        check(abs(rowTop() - y) <= 1f) { "Scrolled to ${rowTop()}, not $y" }
    }

    /** Scrolls the list back as far as it goes. */
    fun scrollToStart() {
        composeRule
            .onNode(hasTestTag(MESSAGE_LIST_TEST_TAG))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, FAR) }
        composeRule.waitForIdle()
    }

    /** The message's row in the list, unclipped, in the window. */
    fun rowBounds(): Rect = node(ROW).layoutInfo.coordinates.run { Rect(positionInWindow(), size.toSize()) }

    fun rowTop(): Float = rowBounds().top

    fun rowBottom(): Float = rowBounds().bottom

    /**
     * Holds the message at [y] until its menu is asked for, and stops the clock there, the finger up again. Returns the
     * window shortly before that, the message pressed.
     */
    fun hold(y: Float): Bitmap {
        val x = node(hasText(TallMessages.START, substring = true)).boundsInWindow.center.x
        composeRule.mainClock.autoAdvance = false
        val downAt = composeRule.mainClock.currentTime
        composeRule.onRoot().performTouchInput {
            down(Offset(x, y))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis - PICTURE_MILLIS)
            move()
        }
        val pressed = image()
        composeRule.onRoot().performTouchInput {
            val heldFor = composeRule.mainClock.currentTime - downAt
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 1 - heldFor)
            move()
            up()
        }
        return pressed
    }

    /** Closes the menu as a screen reader does on the scrim: at once, where a tap lets the clock run on. */
    fun closeNow() {
        val close = composeRule.activity.getString(R.string.message_actions_close)
        composeRule.onNode(hasContentDescription(close)).performSemanticsAction(SemanticsActions.OnClick)
    }

    /** Taps beside the menu, in the corner of the scrim. */
    fun tapBeside() = composeRule.onRoot().performTouchInput { click(bottomRight - Offset(1f, 1f)) }

    /** The frames from now to when nothing has changed for a while or the menu is gone. */
    fun frames(): List<Frame> {
        val frames = mutableListOf(frame())
        while (frames.last().text != null && frames.size < MOST_FRAMES && !frames.isAtRest()) {
            composeRule.mainClock.advanceTimeByFrame()
            frames += frame()
        }
        return frames
    }

    private fun List<Frame>.isAtRest() = size > AT_REST && takeLast(AT_REST).distinct().size == 1

    private fun frame() = Frame(copy()?.top(), image())

    /** The text of the lifted copy, null while there is none. */
    fun copy(): SemanticsNode? =
        composeRule.onAllNodes(COPY_TEXT, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()

    /** The line of the copy's text at [y] in the window. */
    fun lineAt(y: Float): Span {
        val top = checkNotNull(copy()).top()
        val layout = layout()
        val line = layout.getLineForVerticalPosition(y - top)
        return Span((top + layout.getLineTop(line)).toInt(), (top + layout.getLineBottom(line)).toInt())
    }

    /** The word of the copy's text at [place] in the window. */
    fun wordAt(place: Offset): String {
        val at = place - checkNotNull(copy()).layoutInfo.coordinates.positionInWindow()
        val layout = layout()
        val word = layout.getWordBoundary(layout.getOffsetForPosition(at))
        return layout.layoutInput.text.text
            .substring(word.start, word.end)
    }

    private fun layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule
            .onNode(COPY_TEXT, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    /** A column of the window in the bubble's padding, on the side of its text away from the menu. */
    fun besideText(): Int {
        val text = checkNotNull(copy()).boundsInWindow
        val width =
            composeRule
                .onRoot()
                .fetchSemanticsNode()
                .size.width
        val startsLeft = text.left < width - text.right
        return (if (startsLeft) text.right + BESIDE else text.left - BESIDE).toInt()
    }

    fun image(): Bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()

    private fun node(matcher: SemanticsMatcher) =
        composeRule.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode()

    /** One frame: where the top of the copy's text is in the window, null with no copy, and the whole window. */
    class Frame(
        val text: Float?,
        val image: Bitmap,
    ) {
        /** From the row [y], how far up and down the pixels in column [x] are of one color, but for [tolerance]. */
        fun run(
            x: Int,
            y: Int,
            tolerance: Int = 1,
        ): Span {
            val column = IntArray(image.height).also { image.getPixels(it, 0, 1, x, 0, 1, image.height) }
            val color = column[y]
            var top = y
            while (top > 0 && column[top - 1].isLike(color, tolerance)) top--
            var bottom = y
            while (bottom < column.size && column[bottom].isLike(color, tolerance)) bottom++
            return Span(top, bottom)
        }

        override fun equals(other: Any?): Boolean = other is Frame && other.text == text && other.image.sameAs(image)

        override fun hashCode(): Int = text.hashCode()

        private fun Int.isLike(
            other: Int,
            tolerance: Int,
        ) = CHANNELS.all { abs((this shr it and BYTE) - (other shr it and BYTE)) <= tolerance }
    }

    companion object {
        /** Where this node's top is in the window. */
        fun SemanticsNode.top() = layoutInfo.coordinates.positionInWindow().y

        private const val FAR = 10_000f
        private const val MOST_FRAMES = 90
        private const val AT_REST = 8

        /** Longer than taking a picture lets the clock run on. */
        private const val PICTURE_MILLIS = 100L
        private const val BYTE = 0xff
        private const val BESIDE = 5
        private val CHANNELS = listOf(0, 8, 16)
        private val ROW = hasContentDescription(TallMessages.START, substring = true)
        private val COPY_TEXT =
            hasText(TallMessages.START, substring = true) and hasAnyAncestor(hasTestTag(LIFTED_MESSAGE_TAG))
    }
}
