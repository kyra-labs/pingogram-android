package dev.kyralabs.pingogram.core.ui.navigation

/** Where the media of an overlay entry is on its flight (`docs/adr/0053-media-viewer-flight.md`). */
internal enum class OverlayCarriage {
    /** Out of its bubble: on its way to the overlay, or in it. */
    Away,

    /** On its way back to its bubble, the entry having left the back stack. */
    Landing,

    /** Back in its bubble: the entry is gone. */
    Landed,
}
