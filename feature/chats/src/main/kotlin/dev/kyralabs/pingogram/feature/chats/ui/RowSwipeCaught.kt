package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration

/**
 * Tells the row's swipe that the list took the touch the moment it landed: a touch that stops a fling is already a
 * scroll, and the row's drag, which only yields to a list that is still waiting, would take any sideways drift of it.
 * Nothing is read in composition: the list's consumption of the first down is seen in the initial pass, before the
 * row's drag, and the slop the drag reads on each move is made unreachable for that touch
 * ([RowSwipeViewConfiguration]). Compose 1.13 fixes this itself
 * (`ComposeFoundationFlags.isDraggableInitialPassConsumptionFixEnabled`): remove this file, [RowSwipe.caughtByList]
 * and [GuardTouchCaughtByList] when the app updates to it.
 */
internal fun Modifier.watchTouchCaughtByList(swipe: RowSwipe): Modifier =
    pointerInput(swipe) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            swipe.caughtByList = down.isConsumed
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            swipe.caughtByList = false
        }
    }

/** What the row's [SwipeToDismissBox][androidx.compose.material3.SwipeToDismissBox] reads its touch slop from. */
@Composable
internal fun GuardTouchCaughtByList(
    swipe: RowSwipe,
    content: @Composable () -> Unit,
) {
    val base = LocalViewConfiguration.current
    val configuration = remember(base, swipe) { RowSwipeViewConfiguration(base, swipe) }
    CompositionLocalProvider(LocalViewConfiguration provides configuration, content = content)
}

/** [base] with a touch slop the row's drag never reaches while [swipe]'s touch was caught by the list. */
internal class RowSwipeViewConfiguration(
    private val base: ViewConfiguration,
    private val swipe: RowSwipe,
) : ViewConfiguration by base {
    override val touchSlop: Float get() = if (swipe.caughtByList) Float.MAX_VALUE else base.touchSlop
}
