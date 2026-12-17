package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import dev.kyralabs.pingogram.core.ui.trace.MediaViewerTrace

/**
 * Ends [MediaViewerTrace]'s `openMedia` once the viewer shows its pages ([shown]): at the start of the frame after the
 * one that composed them, so that frame has been drawn (`docs/PERFORMANCE.md` §9, as `feature:chat`'s
 * `OpenChatTraceEffect`).
 */
@Composable
internal fun OpenMediaTraceEffect(shown: Boolean) {
    if (!shown) return
    LaunchedEffect(Unit) {
        withFrameNanos { }
        MediaViewerTrace.endOpen()
    }
}

/** The viewer's root, which `OpenMediaBenchmark` waits for (`MainActivity` shows test tags as resource ids). */
internal const val MEDIA_VIEWER_TEST_TAG = "media_viewer"

/**
 * The bottom bar, which shows once the viewer's way in has settled: `OpenMediaBenchmark` waits for it before it closes
 * the viewer, so the way in runs its full length and its `overlayEnter` section ends.
 */
internal const val MEDIA_VIEWER_SETTLED_TEST_TAG = "media_viewer_settled"
