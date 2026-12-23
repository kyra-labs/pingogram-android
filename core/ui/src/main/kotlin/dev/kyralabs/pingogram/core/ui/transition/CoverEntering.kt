package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether the pane the content is composed in is still coming in over another (`CoveringPanes`), or left before it was
 * in; read outside composition as snapshot state. [rememberEnterSettled] waits until this is false, so what the pane
 * needs only once it is in (a conversation's GIF players) takes none of the way in's frames. Never true outside a
 * cover.
 */
val LocalCoverEntering = staticCompositionLocalOf<() -> Boolean> { NeverEntering }

private val NeverEntering: () -> Boolean = { false }
