package dev.kyralabs.pingogram.feature.chat.ui.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.component.rememberSelectionBack
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatSearchEvent
import dev.kyralabs.pingogram.feature.chat.ui.attach.hasScreenReader
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerFocusState

/**
 * The conversation's top bar, or while [searching] the search field in its place ([ChatSearchTopBar], as tall as the
 * bar: [height]), the two cross-fading on the motion scheme's effects springs. [onClose] is the field's back button.
 * The field takes the focus when the user opens search, not when it shows from the start (after a rotation or process
 * death), so the keyboard does not open by itself then.
 */
@Composable
internal fun SearchTopBarSlot(
    searching: Boolean,
    query: TextFieldState,
    height: Dp,
    onClose: () -> Unit,
    topBar: @Composable () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    // Not snapshot state: only the composition that shows the field reads it, after this one set it.
    val closedBefore = remember { ClosedBefore() }
    if (!searching) closedBefore.value = true
    AnimatedContent(
        targetState = searching,
        transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
        label = "searchTopBar",
    ) { shown ->
        if (shown) ChatSearchTopBar(query, height, onClose, focusOnShow = closedBefore.value) else topBar()
    }
}

/**
 * The composer, or while search is open ([search] not null) the search's bar in its place ([ChatSearchBottomBar]).
 * Both are the same floating bar, so what is in it changes and the bar stays: the one that comes fades in quickly over
 * the one that goes, which fades slowly, so the bar never gets thin in between. The height follows on the default
 * spatial spring, for a composer taller than one line. The search's bar shrinks with a predictive back gesture
 * ([backProgress], 0 to 1) that closes search. [focus] is the message field's, null where the user can't write
 * ([FocusAfterSearch]).
 */
@Composable
internal fun SearchBottomBarSlot(
    search: ChatSearchUiState?,
    onEvent: (ChatEvent) -> Unit,
    backProgress: () -> Float,
    focus: ComposerFocusState?,
    composer: @Composable () -> Unit,
) {
    FocusAfterSearch(searching = search != null, focus)
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = search,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.slowEffectsSpec()) using
                SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
        },
        contentAlignment = Alignment.BottomCenter,
        contentKey = { it != null },
        label = "searchBottomBar",
    ) { shown ->
        if (shown != null) {
            ChatSearchBottomBar(shown, onEvent, Modifier.predictiveBackScale(backProgress))
        } else {
            composer()
        }
    }
}

/**
 * Gives the message field the [focus] as search closes with a screen reader on, whose own focus would be lost with
 * the search field. The keyboard stays closed, for the user to go on reading. Nothing without a screen reader, or
 * without a message field (null).
 */
@Composable
private fun FocusAfterSearch(
    searching: Boolean,
    focus: ComposerFocusState?,
) {
    val context = LocalContext.current
    // Read and written in the effect only, so nothing recomposes for it.
    var wasSearching by remember { mutableStateOf(searching) }
    LaunchedEffect(searching) {
        val closes = wasSearching && !searching
        wasSearching = searching
        if (closes && context.hasScreenReader()) focus?.request(withKeyboard = false)
    }
}

/** Whether the top bar showed without search before, since which opening search focuses its field. */
private class ClosedBefore {
    var value = false
}

/**
 * Closes search with back while it is [open] ([ChatSearchEvent.Close]), and the gesture's progress for its bar to
 * follow; not while [selecting]: selection mode shows over search, and back leaves it first.
 */
@Composable
internal fun rememberSearchBack(
    open: Boolean,
    selecting: Boolean,
    onEvent: (ChatEvent) -> Unit,
): Animatable<Float, AnimationVector1D> =
    rememberSelectionBack(enabled = open && !selecting) { onEvent(ChatSearchEvent.Close) }
