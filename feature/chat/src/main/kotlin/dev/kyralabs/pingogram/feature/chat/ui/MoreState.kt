package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import kotlin.math.roundToInt

/**
 * "More" at the end of a message's open menu (`docs/DESIGN_SYSTEM.md` §6 "Message actions"), which unfolds the actions
 * the user switched off below it: closed as the menu opens.
 */
@Stable
internal class MoreState {
    var isOpen by mutableStateOf(false)
        private set

    /** Whether a finger is on the menu ([tracksTouch]). */
    var isTouched by mutableStateOf(false)

    /** Where "More" begins in what the menu scrolls ([marksMore]), in pixels. */
    var top by mutableIntStateOf(0)

    /** How wide "More" is, in pixels; not observed. */
    var width = 0

    fun toggle() {
        isOpen = !isOpen
    }
}

/** Reports to [more] whether a finger is on the menu, wherever it landed; it takes no touch. */
internal fun Modifier.tracksTouch(more: MoreState): Modifier =
    pointerInput(more) {
        awaitPointerEventScope {
            while (true) more.isTouched = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
        }
    }

/** Marks where "More" is among what the menu scrolls, for [FollowMore], and how wide, for [UnderMore]. */
internal fun Modifier.marksMore(more: MoreState): Modifier =
    onPlaced {
        more.top = it.positionInParent().y.roundToInt()
        more.width = it.size.width
    }
