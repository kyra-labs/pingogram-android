package dev.kyralabs.pingogram.feature.chat.ui.gif

import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.core.ui.transition.LocalSurfacePlayback
import dev.kyralabs.pingogram.core.ui.transition.SurfacePlayback

/**
 * The GIF of file [fileId] in its bubble ([ChatGifs], once its GIFs are set up: [inline]): the bubble's turn to play
 * while at least a fifth of it is in the window ([InlineGifs.MIN_VISIBLE_FRACTION]) and its file is on the device, and
 * while it has its turn, a surface over its still that the GIF plays on: see-through until the first frame, so the
 * still shows until then. The GIF covers the bubble's box at its own shape, cropped like the still where the box is
 * not its shape ([gifCropTransform]): the file's display size once it plays, the message's [size] until then. Whether
 * it has its turn, so the bubble can leave its badge out.
 */
@Composable
internal fun BoxScope.inlineGifSurface(
    gifs: ChatGifs,
    inline: InlineGifs,
    fileId: Int,
    size: IntSize,
): Boolean {
    // Taken where the bubble is shown, not while composing it: a composition left unused leaves no slot behind.
    var slot by remember { mutableStateOf<GifSlot?>(null) }
    DisposableEffect(inline) {
        val taken = inline.slot()
        slot = taken
        onDispose {
            TeardownTrace.section("chat.gifSlot.leave", taken::leave)
            slot = null
        }
    }
    val shown = slot ?: return false
    val path = gifs.downloadedPath(fileId)
    SideEffect { shown.path = path }
    Box(
        Modifier
            .matchParentSize()
            .onVisibilityChanged(minFractionVisible = InlineGifs.MIN_VISIBLE_FRACTION) { shown.visible = it },
    )
    // Read here, not through the turns given up after it: the surface then goes in the very frame it is released in.
    // Derived, so Back's hold, which changes nothing here, recomposes no bubble.
    val playback = LocalSurfacePlayback.current
    val released by remember(playback) { derivedStateOf { playback() == SurfacePlayback.Release } }
    val surfaceShown = shown.hasTurn && !released
    if (surfaceShown) {
        tracedDisposal("chat.gifSurface.dispose") {
            var box by remember { mutableStateOf(IntSize.Zero) }
            val video = shown.displaySize ?: size
            AndroidEmbeddedExternalSurface(
                modifier = Modifier.matchParentSize().onSizeChanged { box = it },
                isOpaque = false,
                transform = remember(video, box) { gifCropTransform(video, box) },
            ) {
                onSurface { surface, _, _ ->
                    shown.surface = surface
                    surface.onDestroyed { if (shown.surface === surface) shown.surface = null }
                }
            }
        }
    }
    return surfaceShown
}
