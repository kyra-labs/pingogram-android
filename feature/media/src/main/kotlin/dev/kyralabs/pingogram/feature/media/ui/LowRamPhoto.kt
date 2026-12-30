package dev.kyralabs.pingogram.feature.media.ui

import android.app.ActivityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight

/**
 * Whether this is a low-RAM phone (`ActivityManager.isLowRamDevice`); the viewer's route says. There a photo's full
 * size is decoded beside nothing else: after its flight, and no larger than the window until the person zooms
 * (`docs/adr/0053-media-viewer-flight.md`, decision 8).
 */
internal val LocalLowRamDevice = staticCompositionLocalOf { false }

/** Whether the system counts this phone as low on memory. */
@Composable
internal fun rememberLowRamDevice(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
}

/**
 * A low-RAM phone's full size of [media], fading in through [alpha]: decoded once a flown media rests open (until then
 * the bubble's copy shows as it is, where memory has it), to fit the window, and at the size zooming shows sharp only
 * once the page is [zoomed]; that one fades in over the fitted one, which then goes. Of the fitted one, [picture]
 * learns whether it has transparent parts and [failure] whether it could be decoded.
 */
@Composable
internal fun BoxScope.LowRamFullSize(
    media: ViewerMedia.Image,
    picture: PictureAlpha,
    alpha: Animatable<Float, AnimationVector1D>,
    zoomed: Boolean,
    failure: PictureFailure,
) {
    val full = media.full
    val fileId = full.file.id
    val window = LocalWindowInfo.current.containerSize
    val due = LocalMediaFlight.current == null || rememberNeighboursAhead()
    // Nothing to show before it is decoded but the copy in memory: without one, what is under this stays.
    if (!due && cachedImageKey(fileId) == null) return
    var everZoomed by remember(fileId) { mutableStateOf(false) }
    if (zoomed && !everZoomed) SideEffect { everZoomed = true }
    val fitted = remember(full, window) { viewerDecodeSize(full.width, full.height, window, headroom = 1) }
    val sharp = remember(full, window) { viewerDecodeSize(full.width, full.height, window) }
    val sharpAlpha = rememberViewerImageAlpha(fileId)
    val sharpShown by remember(sharpAlpha) { derivedStateOf { sharpAlpha.value >= 1f } }
    if (!sharpShown) {
        ViewerImage(
            fileId,
            fitted.width,
            fitted.height,
            Modifier.matchParentSize(),
            alpha = alpha,
            fromMemory = !due,
            picture = picture,
            onShown = failure::onShown,
            onError = failure::onError,
        )
    }
    if (due && everZoomed && sharp != fitted) {
        ViewerImage(fileId, sharp.width, sharp.height, Modifier.matchParentSize(), alpha = sharpAlpha)
    }
}
