package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.decode.DataSource
import coil3.request.ImageRequest
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.Thumbnail
import dev.kyralabs.pingogram.core.domain.model.ThumbnailFormat
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.transition.ShownPicture
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * A square image of the profile (a profile photo in the carousel, a photo, video or GIF in the shared media grid):
 * TDLib file [fileId] decoded by Coil at [sizePx] × [sizePx] (`docs/PERFORMANCE.md` §4), downloaded at visible priority
 * by the fetcher, faded in on the motion scheme's default effects spring over a tonal placeholder in
 * [placeholderColor] (`surfaceContainerHighest` unless the caller's container asks for another) once it is loaded
 * from disk, at once when Coil's memory cache has it, so a grid does not
 * flicker while it scrolls. [colorFilter] tints it, e.g. the dark theme's dim of media
 * (`pingogramColors.mediaColorFilter`, `docs/DESIGN_SYSTEM.md` §10). Without a file only the placeholder shows.
 * Decorative: the item around it describes it. A photo that opens in full screen flies there with what [shown] keeps.
 */
@Composable
internal fun ProfileImage(
    fileId: Int?,
    sizePx: Int,
    modifier: Modifier = Modifier,
    colorFilter: ColorFilter? = null,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    shown: ShownPicture? = null,
) {
    Box(modifier.background(placeholderColor)) {
        if (fileId != null) {
            val alpha = remember(fileId) { Animatable(0f) }
            FadingImage(
                fileId = fileId,
                sizePx = sizePx,
                fade = alpha,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(if (shown != null) Modifier.mediaOriginPicture(picture = shown) else Modifier)
                        .graphicsLayer { this.alpha = alpha.value },
                colorFilter = colorFilter,
                shown = shown,
            )
        }
    }
}

/**
 * TDLib file [fileId] decoded by Coil at [sizePx] × [sizePx], cropped to a square. [fade], from 0, goes to 1 as it can
 * show: on the motion scheme's default effects spring once it is loaded from disk, at once when Coil's memory cache
 * has it. [modifier] draws the image that far in. [shown] gets the decoded copy.
 */
@Composable
internal fun FadingImage(
    fileId: Int,
    sizePx: Int,
    fade: Animatable<Float, AnimationVector1D>,
    modifier: Modifier = Modifier,
    colorFilter: ColorFilter? = null,
    shown: ShownPicture? = null,
) {
    AsyncImage(
        model = rememberSquareRequest(fileId, sizePx),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        colorFilter = colorFilter,
        onSuccess = rememberFadeIn(fade, shown),
    )
}

/**
 * [FadingImage] for a picture that moves to another place in the composition (`movableContentOf`): an `AsyncImage`
 * leaves the layout for that, and would then be empty until it has asked for its image again.
 */
@Composable
internal fun MovingImage(
    fileId: Int,
    sizePx: Int,
    fade: Animatable<Float, AnimationVector1D>,
    shown: ShownPicture,
    modifier: Modifier = Modifier,
) {
    val painter =
        rememberAsyncImagePainter(
            model = rememberSquareRequest(fileId, sizePx),
            onSuccess = rememberFadeIn(fade, shown),
            contentScale = ContentScale.Crop,
        )
    Image(painter, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}

@Composable
private fun rememberSquareRequest(
    fileId: Int,
    sizePx: Int,
): ImageRequest {
    val context = LocalPlatformContext.current
    return remember(context, fileId, sizePx) {
        ImageRequest
            .Builder(context)
            .data(TdlibFileImage(fileId))
            .size(sizePx.coerceAtLeast(1))
            .build()
    }
}

/** Fades a loaded image in with [fade] and keeps its decoded copy in [shown]. */
@Composable
private fun rememberFadeIn(
    fade: Animatable<Float, AnimationVector1D>,
    shown: ShownPicture?,
): (AsyncImagePainter.State.Success) -> Unit {
    val scope = rememberCoroutineScope()
    val fadeIn = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    return { state ->
        shown?.bitmap = (state.result.image as? BitmapImage)?.bitmap?.asImageBitmap()
        // Coil's own crossfade is a tween (DESIGN_SYSTEM.md §5), so the fade is ours.
        val loaded = state.result.dataSource
        if (loaded == DataSource.DISK || loaded == DataSource.NETWORK) {
            scope.launch { fade.animateTo(1f, fadeIn) }
        } else {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { fade.snapTo(1f) }
        }
    }
}

/**
 * The file of the smallest size of the photo whose shorter side covers [sizePx] (so a square crop of it fills the
 * cell), or the largest one if none does (`docs/PERFORMANCE.md` §7); null for a photo without sizes.
 */
internal fun Photo.fileIdFor(sizePx: Int): Int? {
    val bySide = sizes.sortedBy { minOf(it.width, it.height) }
    return (bySide.firstOrNull { minOf(it.width, it.height) >= sizePx } ?: bySide.lastOrNull())?.file?.id
}

/** The file of a video's or GIF's preview image, if it is one Coil decodes (not an MPEG-4 or WebM preview). */
internal val Thumbnail.imageFileId: Int?
    get() =
        when (format) {
            ThumbnailFormat.Jpeg, ThumbnailFormat.Png, ThumbnailFormat.Webp, ThumbnailFormat.Gif -> file.id
            ThumbnailFormat.Mpeg4, ThumbnailFormat.Webm, ThumbnailFormat.Tgs -> null
        }
