package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeLayoutState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints

/**
 * [content] composed in slices beside the frames that draw something else (a media's flight,
 * `docs/adr/0053-media-viewer-flight.md`, decision 3), filling what its parent gives it: each frame composes as much
 * as [OverlaySlices] allows and stops; once all of it is composed it is applied, measured in the next frame, and
 * placed in the one after. Applied, it is in the tree and its effects run; it is placed and drawn only from the
 * frame [onPlaced] hears of.
 */
@Composable
internal fun SlicedContent(
    modifier: Modifier = Modifier,
    onPlaced: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val state = remember { SubcomposeLayoutState() }
    val latest = rememberUpdatedState(content)
    // One lambda for the slices and for the layout, which takes the slot composed ahead only for the same content.
    val slot: @Composable () -> Unit = remember { { latest.value() } }
    val slices = LocalOverlaySlices.current ?: rememberFrameShareSlices()
    val placed = rememberUpdatedState(onPlaced)
    var constraints by remember { mutableStateOf<Constraints?>(null) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(state, slices) {
        if (ready) return@LaunchedEffect
        val paused = state.createPausedPrecomposition(SLOT, slot)
        var composed: SubcomposeLayoutState.PrecomposedSlotHandle? = null
        try {
            // The first slice in the frame this composed in, then one in each frame after.
            while (!paused.resume(slices.slice())) withFrameNanos {}
            composed = paused.apply()
            withFrameNanos {}
            // Measured in a frame of its own, ahead of the one that places it.
            constraints?.let { given -> repeat(composed.placeablesCount) { composed.premeasure(it, given) } }
            withFrameNanos {}
            ready = true
        } finally {
            // Left before it was placed: what was composed ahead goes with it.
            if (composed == null) {
                paused.cancel()
            } else if (!ready) {
                composed.dispose()
            }
        }
        placed.value()
    }
    SubcomposeLayout(state, modifier) { given ->
        constraints = given
        val placeables = if (ready) subcompose(SLOT, slot).map { it.measure(given) } else emptyList()
        layout(given.maxWidth, given.maxHeight) { placeables.forEach { it.place(0, 0) } }
    }
}

/** [FrameShareSlices] of the display this is shown on, at the rate it refreshes now. */
@Composable
private fun rememberFrameShareSlices(): OverlaySlices {
    val view = LocalView.current
    return remember(view) {
        FrameShareSlices(frameNanos = { (NANOS_PER_SECOND / (view.display?.refreshRate ?: DEFAULT_HZ)).toLong() })
    }
}

private const val SLOT = "content"

private const val NANOS_PER_SECOND = 1_000_000_000f

/** The rate assumed for a view not on a display yet. */
private const val DEFAULT_HZ = 60f
