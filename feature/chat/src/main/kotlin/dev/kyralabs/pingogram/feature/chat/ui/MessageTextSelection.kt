package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.coroutines.flow.first

/**
 * The text selected in a list of messages (`docs/DESIGN_SYSTEM.md` §6 "Message actions"): of one message at a time,
 * whose text alone then sits in the platform's [SelectionContainer] ([SelectedMessageText]), so no other message pays
 * for one.
 */
@Stable
internal class MessageTextSelection {
    /** The text with the selection, by the holder of its layout; null while nothing is selected. */
    private var text by mutableStateOf<TextLayoutHolder?>(null)
    private var selected = TextRange.Zero

    /** Where in its text the selection began. */
    val beganAt: Int get() = selected.start

    /** What the platform shows and the user changes; a new one for each text. */
    var state = SelectionState()
        private set

    val isActive: Boolean get() = text != null

    /** Whether the selection is in the text laid out in [layout]. */
    fun isIn(layout: TextLayoutHolder): Boolean = text === layout

    /**
     * Selects [part], in place of what is selected; again only as a finger or a mouse reaches further. A mouse that
     * hasn't passed a character yet starts nothing.
     */
    fun select(part: PressedPart.Text) {
        val isShown = isIn(part.layout)
        if (!isShown && part.selected.collapsed) return
        if (isShown && part.isDragged && part.selected == selected) return
        selected = part.selected
        if (isShown) {
            state.select(selected)
        } else {
            state = SelectionState()
            text = part.layout
        }
    }

    /** Nothing is selected any more. */
    fun end() {
        text = null
    }

    /** The text of [shown] is gone, or its selection: ends it, unless another one started meanwhile. */
    fun end(shown: SelectionState) {
        if (state === shown) end()
    }

    /**
     * Selects once the text is laid out in its container, and ends as the platform or the user clears it, at
     * once where nothing could be selected: the next tap is the message's again.
     */
    suspend fun follow(shown: SelectionState) {
        withFrameNanos {}
        shown.select(selected)
        snapshotFlow { shown.selectedTexts.all { it.isEmpty() } }.first { it }
        end(shown)
    }
}

/**
 * [content], the text of message [messageId] that [selection] is in, with the platform's handles and toolbar: Copy,
 * Select all and, where the user may reply ([canQuote]), Quote ([onEvent]). Presses on it stay the row's, which starts
 * the selection ([PressedPart.Text]), so that one on a link or on code selects no word. The handles and the toolbar
 * show only between the bars over the list ([endsAtBars]).
 */
@Composable
internal fun SelectedMessageText(
    selection: MessageTextSelection,
    messageId: Long,
    canQuote: Boolean,
    onEvent: (ChatEvent) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = selection.state
    val quoteLabel = stringResource(R.string.quote_action)
    val quote =
        if (canQuote) {
            Modifier.quotes(state, quoteLabel) { selected ->
                selection.end()
                onEvent(ReplyEvent.Quote(messageId, selected, at = selection.beganAt))
            }
        } else {
            Modifier
        }
    Box(modifier.clearOfBars().endsAtBars(), propagateMinConstraints = true) {
        SelectionContainer(state = state, modifier = quote, content = content)
        // Over the container, which would start selecting by itself at the row's long-press timeout.
        Spacer(Modifier.matchParentSize().pointerInput(Unit) {})
    }
    LaunchedEffect(selection, state) { selection.follow(state) }
    DisposableEffect(selection, state) {
        onDispose { selection.end(state) }
    }
}

/** "Quote", called [label], beside the platform's actions on the text selected in [selection]. */
internal fun Modifier.quotes(
    selection: SelectionState,
    label: String,
    onQuote: (List<String>) -> Unit,
): Modifier =
    appendTextContextMenuComponents {
        val selected = selection.selectedTexts.map { it.text }
        if (selected.any { it.isNotBlank() }) {
            item(QuoteMenuKey, label, R.drawable.ic_format_quote) {
                close()
                onQuote(selected)
            }
        }
    }

/** The key of "Quote" in the selection's menu. */
private data object QuoteMenuKey

/** A tap anywhere on this element ends [selection] and does nothing else; holding and scrolling keep it. */
internal fun Modifier.endsTextSelection(selection: MessageTextSelection): Modifier =
    pointerInput(selection) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (selection.isActive && awaitTapUp(down, PointerEventPass.Initial)) selection.end()
        }
    }

/** Back ends [selection] first. */
@Composable
internal fun TextSelectionBack(selection: MessageTextSelection) {
    BackHandler(enabled = selection.isActive) { selection.end() }
}
