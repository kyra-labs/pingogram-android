package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.TextRange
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
    private var word = TextRange.Zero

    /** What the platform shows and the user changes; a new one for each text. */
    var state = SelectionState()
        private set

    val isActive: Boolean get() = text != null

    /** Whether the selection is in the text laid out in [layout]. */
    fun isIn(layout: TextLayoutHolder): Boolean = text === layout

    /** Selects [word] of the text laid out in [layout], in place of what is selected. */
    fun start(
        layout: TextLayoutHolder,
        word: TextRange,
    ) {
        this.word = word
        if (isIn(layout)) {
            state.select(word)
        } else {
            state = SelectionState()
            text = layout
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
     * Selects the word once its text is laid out in its container, and ends as the platform or the user clears it, at
     * once where nothing could be selected: the next tap is the message's again.
     */
    suspend fun follow(shown: SelectionState) {
        withFrameNanos {}
        shown.select(word)
        snapshotFlow { shown.selectedTexts.all { it.isEmpty() } }.first { it }
        end(shown)
    }
}

/**
 * [content], the text that [selection] is in, with the platform's handles and toolbar: Copy and Select all. Presses on
 * it stay the row's, which starts the selection ([PressedPart.Text]), so that one on a link or on code selects no word.
 */
@Composable
internal fun SelectedMessageText(
    selection: MessageTextSelection,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = selection.state
    Box(modifier, propagateMinConstraints = true) {
        SelectionContainer(state = state, content = content)
        // Over the container, which would start selecting by itself at the row's long-press timeout.
        Spacer(Modifier.matchParentSize().pointerInput(Unit) {})
    }
    LaunchedEffect(selection, state) { selection.follow(state) }
    DisposableEffect(selection, state) {
        onDispose { selection.end(state) }
    }
}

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
