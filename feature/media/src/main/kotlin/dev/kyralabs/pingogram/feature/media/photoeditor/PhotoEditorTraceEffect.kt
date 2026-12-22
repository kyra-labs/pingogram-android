package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import dev.kyralabs.pingogram.core.ui.trace.PhotoEditorTrace

/**
 * Ends [PhotoEditorTrace] once the editor shows its photo ([shown]): at the start of the frame after the one that
 * composed it, so that frame has been drawn (`docs/PERFORMANCE.md` §9, as `OpenMediaTraceEffect`).
 */
@Composable
internal fun PhotoEditorTraceEffect(shown: Boolean) {
    if (!shown) return
    LaunchedEffect(Unit) {
        withFrameNanos { }
        PhotoEditorTrace.end()
    }
}
