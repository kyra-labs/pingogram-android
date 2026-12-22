package dev.kyralabs.pingogram.core.ui.navigation

import androidx.compose.runtime.ShouldPauseCallback
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How much of each frame an overlay's content may take to compose beside its media's flight
 * (`docs/adr/0053-media-viewer-flight.md`, decision 3): [slice] starts one frame's share and gives what tells the
 * composition to stop for that frame. Tests give their own, so no frame of theirs depends on the machine's speed.
 */
fun interface OverlaySlices {
    fun slice(): ShouldPauseCallback
}

/** The [OverlaySlices] of the host's overlays; null for [FrameShareSlices] on the window's display. */
val LocalOverlaySlices = staticCompositionLocalOf<OverlaySlices?> { null }
