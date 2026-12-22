package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight

/**
 * Whether the screen below [overlays] holds its animations. Under the one overlay left, a viewer whose media flies
 * back with the scrim gone, it plays again from then, not from the spring's rest. Whoever asks reads the flight,
 * so the scrim's going composes nothing.
 */
@Composable
internal fun rememberBelowPaused(
    overlays: Int,
    flight: MediaFlight?,
): () -> Boolean {
    val outer = LocalAnimationsPaused.current
    val shown = rememberUpdatedState(overlays)
    return remember(outer, flight) {
        { (shown.value > 0 && !(shown.value == 1 && flight?.uncovered == true)) || outer() }
    }
}
