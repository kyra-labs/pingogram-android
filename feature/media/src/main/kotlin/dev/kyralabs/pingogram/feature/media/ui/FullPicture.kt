package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * The full size of [media], fading in through [alpha], and over it the squares decoded for its [zoom]: one picture, on
 * light checks where it has transparent parts ([onChecks]).
 */
@Composable
internal fun BoxScope.FullPicture(
    media: ViewerMedia.Image,
    zoom: PageZoom,
    alpha: Animatable<Float, AnimationVector1D>,
    failure: PictureFailure,
) {
    val picture = rememberPictureAlpha(media.full.file.id)
    val shownAt = { zoom.state?.zoom?.scale ?: 1f }
    Box(Modifier.matchParentSize().onChecks(picture, { alpha.value }, shownAt)) {
        if (LocalLowRamDevice.current) {
            LowRamFullSize(media, picture, alpha, zoom.regions.sharpensWhole(zoom.isZoomed), failure)
        } else {
            val window = LocalWindowInfo.current.containerSize
            val decode = remember(media.full, window) { viewerDecodeSize(media.full.width, media.full.height, window) }
            ViewerImage(
                media.full.file.id,
                decode.width,
                decode.height,
                Modifier.matchParentSize(),
                alpha = alpha,
                picture = picture,
                onShown = failure::onShown,
                onError = failure::onError,
            )
        }
        RegionLayer(zoom.regions, zoom.bounds, picture)
    }
}
