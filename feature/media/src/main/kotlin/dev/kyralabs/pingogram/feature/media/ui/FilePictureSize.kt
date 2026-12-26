package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.fittedSize
import dev.kyralabs.pingogram.feature.media.ui.zoom.maxScaleFor
import kotlinx.collections.immutable.ImmutableMap

/**
 * The real size of [media] in pixels: a photo's own, which Telegram gives; a picture sent as a file's once its file is
 * on the device and was read ([LocalPictureSizes]). Null while it is not known, and for other media; [IntSize.Zero]
 * for a file that can't be read as a picture.
 */
@Composable
internal fun rememberPictureSize(
    media: ViewerMedia,
    files: ImmutableMap<Int, FileState>,
): IntSize? =
    when {
        media !is ViewerMedia.Image -> null
        !media.isFilePicture -> IntSize(media.width, media.height)
        else -> rememberFileSize((files[media.fileId] as? FileState.Downloaded)?.path)
    }

/** The size of the picture file at [path], read off the main thread; null without one or until it was read. */
@Composable
private fun rememberFileSize(path: String?): IntSize? {
    val sizes = LocalPictureSizes.current
    val size by produceState(path?.let(sizes::known), sizes, path) { value = path?.let { sizes.of(it) } }
    return size
}

/**
 * The page's [ZoomBounds] for [media] in [container]: fitted in its real shape where [rememberPictureSize] knows it,
 * else in the shape Telegram or its thumbnail gives, and zooming as far as its real size takes ([maxScaleFor]).
 */
@Composable
internal fun rememberPageBounds(
    media: ViewerMedia,
    files: ImmutableMap<Int, FileState>,
    container: Size,
): ZoomBounds {
    val pixels = rememberPictureSize(media, files) ?: IntSize.Zero
    return remember(media.width, media.height, container, pixels) {
        val shape = pixels.takeIf { it != IntSize.Zero } ?: IntSize(media.width, media.height)
        val fitted = ZoomBounds(container, fittedSize(shape.width, shape.height, container))
        fitted.copy(maxScale = maxScaleFor(fitted, pixels))
    }
}

/**
 * Whether the full size of [media] waits for its real size: a picture sent as a file, on the device, whose size is
 * being read. Its page takes the file's shape before the picture shows in it, so the picture never moves.
 */
@Composable
internal fun awaitsPictureSize(
    media: ViewerMedia.Image,
    files: ImmutableMap<Int, FileState>,
): Boolean = files[media.fileId] is FileState.Downloaded && rememberPictureSize(media, files) == null
