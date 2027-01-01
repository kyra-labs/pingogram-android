package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import kotlinx.coroutines.flow.drop
import kotlin.math.abs

/**
 * The line of a row that swipes ([SwipeToEndSession], `ReminderSwipe`): where letting go acts, the box's own
 * [threshold] for the row's [width]. Not the [state]'s target value, which turns halfway wherever the threshold is.
 */
@Stable
internal class SwipeLine(
    private val state: SwipeToDismissBoxState,
    private val threshold: (Float) -> Float,
) {
    /** The row's width in pixels, the distance of a full swipe. */
    var width by mutableIntStateOf(0)

    /** Whether the row is past the line, on either side. */
    val isPast by derivedStateOf {
        // Settled also stands for no offset yet (before the first layout), which requireOffset would refuse.
        state.dismissDirection != SwipeToDismissBoxValue.Settled &&
            width > 0 &&
            abs(state.requireOffset()) >= threshold(width.toFloat())
    }
}

/**
 * The [SwipeLine] of [state], with a `Threshold` haptic each time the user's own swipe crosses it, either way; not when
 * the row springs back by itself after a swipe that acted (`docs/DESIGN_SYSTEM.md` §5.1).
 */
@Composable
internal fun rememberSwipeLine(
    state: SwipeToDismissBoxState,
    threshold: (Float) -> Float,
): SwipeLine {
    val haptics by rememberUpdatedState(LocalAppHaptics.current)
    val line = remember(state) { SwipeLine(state, threshold) }
    LaunchedEffect(line) {
        snapshotFlow { line.isPast }
            .drop(1)
            .collect {
                // A row that acted has settled away, and is settled again only once it is back.
                if (state.settledValue == SwipeToDismissBoxValue.Settled) haptics.perform(AppHapticEffect.Threshold)
            }
    }
    return line
}
