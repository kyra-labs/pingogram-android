package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What content playing on a surface of its own (a GIF's) does as the screen it is on leaves, read where it plays
 * (outside composition, as snapshot state). [CoveringPanes][dev.kyralabs.pingogram.core.ui.component.CoveringPanes]'
 * cover holds from Back, so its layer is not drawn again for every frame of its way out, and releases the frame after
 * it has left, a frame of its own before its teardown. Always [Play] unless provided.
 */
enum class SurfacePlayback {
    /** Plays as usual. */
    Play,

    /** Keeps its surface and the frame on it, decoding nothing more. */
    Hold,

    /** Gives its surface up. */
    Release,
}

/** [SurfacePlayback] for the content it is provided to. */
val LocalSurfacePlayback = staticCompositionLocalOf<() -> SurfacePlayback> { AlwaysPlay }

private val AlwaysPlay: () -> SurfacePlayback = { SurfacePlayback.Play }
