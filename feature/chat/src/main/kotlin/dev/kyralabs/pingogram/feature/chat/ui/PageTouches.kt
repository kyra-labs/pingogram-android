package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/**
 * The presses and the mouse wheel's turns on a page with messages, wherever they land ([countTouches]). A message's tap
 * that waits to open its actions ([bubbleTaps]) compares the [count]: once anything else was touched, it opens nothing.
 */
internal class PageTouches {
    var count = 0
        private set

    fun add() {
        count++
    }
}

/** Counts the presses and scrolls on this page in [touches], before anything on it sees them; it takes none. */
internal fun Modifier.countTouches(touches: PageTouches): Modifier =
    pointerInput(touches) {
        awaitPointerEventScope {
            while (true) {
                val type = awaitPointerEvent(PointerEventPass.Initial).type
                if (type == PointerEventType.Press || type == PointerEventType.Scroll) touches.add()
            }
        }
    }
