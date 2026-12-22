package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.ShouldPauseCallback

/**
 * Slices of a fixed share of the display's frame: half of it, which leaves the other half to the frame's own work
 * (the flight's draw). At 60 Hz a slice is twice as long as at 120 Hz; a slow CPU takes more slices, never a longer
 * one. A composable that takes longer than a slice by itself still runs whole: composition stops only between them.
 */
internal class FrameShareSlices(
    private val frameNanos: () -> Long,
    private val nanoTime: () -> Long = System::nanoTime,
) : OverlaySlices {
    override fun slice(): ShouldPauseCallback {
        val end = nanoTime() + frameNanos() / FRAME_SHARE
        return ShouldPauseCallback { nanoTime() >= end }
    }

    private companion object {
        const val FRAME_SHARE = 2
    }
}
