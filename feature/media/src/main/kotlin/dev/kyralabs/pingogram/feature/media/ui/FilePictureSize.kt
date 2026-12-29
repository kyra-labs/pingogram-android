package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.fittedSize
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
        else -> rememberFileSize(media.fileId, (files[media.fileId] as? FileState.Downloaded)?.path)
    }

/** The size of file [fileId]'s picture at [path], read off the main thread; null without one or until it was read. */
@Composable
private fun rememberFileSize(
    fileId: Int,
    path: String?,
): IntSize? {
    val sizes = LocalPictureSizes.current
    val size by produceState(path?.let { sizes.known(fileId, it) }, sizes, fileId, path) {
        value = path?.let { sizes.of(fileId, it) }
    }
    return size
}

/**
 * [item] as its page shows it: a picture sent as a file that came without a thumbnail, and so without a shape, in the
 * shape read from its file once that is on the device; any other item as it is. Until then, and for a file that
 * can't be read, it has no shape and its page shows no picture; [failure] is told of a file that can't be read.
 */
@Composable
internal fun rememberShapedItem(
    item: MediaItem,
    files: ImmutableMap<Int, FileState>,
    failure: PictureFailure,
): MediaItem {
    val media = item.media
    if (media !is ViewerMedia.Image || media.hasShape) return item
    val read = rememberPictureSize(media, files)
    // Its picture is never asked for without a shape, so nothing else would find out.
    if (read == IntSize.Zero) SideEffect(failure::onUnreadable)
    return remember(item, read) {
        if (read == null || read == IntSize.Zero) item else item.copy(media = media.shaped(read.width, read.height))
    }
}

/**
 * The page's [ZoomBounds] for [media] in [container]: fitted in its real shape where [rememberPictureSize] knows it,
 * else in the shape Telegram or its thumbnail gives, and zooming as far as its real size takes. Where the picture
 * shows in another shape than was read (`PictureSizes.shapeAtRest`), in that one, with its size unknown.
 */
@Composable
internal fun rememberPageBounds(
    media: ViewerMedia,
    files: ImmutableMap<Int, FileState>,
    container: Size,
): ZoomBounds {
    val read = rememberPictureSize(media, files) ?: IntSize.Zero
    // Shown turned otherwise than the size was read: fitted as it shows, and zoomed as a picture of unknown size.
    val shown = LocalPictureSizes.current.shapeAtRest(media.fileId)
    val pixels = if (shown == null) read else IntSize.Zero
    return remember(media.width, media.height, container, pixels, shown) {
        val shape = shown ?: pixels.takeIf { it != IntSize.Zero } ?: IntSize(media.width, media.height)
        ZoomBounds(container, fittedSize(shape.width, shape.height, container), pixels)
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
