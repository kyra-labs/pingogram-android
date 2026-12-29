package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics

/**
 * Asks the composer's text field for the focus, which opens the keyboard: when the user starts a reply or an edit
 * (`ChatEffect.FocusComposer`), not when a draft brings a reply back as the chat opens. Each [request] counts once:
 * the composer that shows takes it, or the next one to show, and one that shows later (after a rotation, the search or
 * selection mode) doesn't ask again.
 */
@Stable
internal class ComposerFocusState {
    /** How often the focus was asked for. */
    var requests by mutableIntStateOf(0)
        private set

    /** Whether the field opens the keyboard when it gets the focus; false from a quiet [request] until it loses it. */
    var opensKeyboard by mutableStateOf(true)
        private set

    private var taken = 0

    /** Asks for the focus; not [withKeyboard], the keyboard stays closed until the user taps the field. */
    fun request(withKeyboard: Boolean = true) {
        opensKeyboard = withKeyboard
        requests++
    }

    /** Whether the field has to take the focus for [request], its number in [requests]: once for each. */
    fun take(request: Int): Boolean = (request > taken).also { if (it) taken = request }

    fun onFocusChanged(focused: Boolean) {
        if (!focused) opensKeyboard = true
    }

    /** Opens the keyboard for the field that has the focus without it. */
    fun openKeyboard() {
        opensKeyboard = true
    }
}

/**
 * The composer's [ComposerFocusState]; with [requestAtStart] (a chat opened from the list with a hardware keyboard),
 * already asked once, so the field takes the focus as soon as it shows.
 */
@Composable
internal fun rememberComposerFocusState(requestAtStart: Boolean = false): ComposerFocusState =
    remember { ComposerFocusState().apply { if (requestAtStart) request() } }

/** A focus requester for the text field, which takes the focus each time [focus] is asked for it. */
@Composable
internal fun rememberFocusRequester(focus: ComposerFocusState): FocusRequester {
    val requester = remember { FocusRequester() }
    // The request the field was composed with, so it knows by then whether to open the keyboard.
    val request = focus.requests
    LaunchedEffect(request) {
        if (focus.take(request)) requester.requestFocus()
    }
    return requester
}

/**
 * A screen reader's tap on the field opens the keyboard also while the field has the focus without it
 * ([ComposerFocusState.opensKeyboard]). Compose itself only asks for the keyboard to show then, which does nothing as
 * long as the field takes no input.
 */
internal fun Modifier.opensKeyboardOnTap(focus: ComposerFocusState): Modifier =
    semantics {
        if (!focus.opensKeyboard) {
            onClick {
                focus.openKeyboard()
                true
            }
        }
    }
