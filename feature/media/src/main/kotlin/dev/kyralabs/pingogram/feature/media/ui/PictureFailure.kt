package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import coil3.request.ErrorResult
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageException
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import kotlinx.collections.immutable.ImmutableMap

/**
 * Whether a page's picture can't be shown: its file is damaged, or of a kind this phone can't read. A file that did
 * not come, or is gone again, is none of it: it can still be downloaded.
 */
@Stable
internal class PictureFailure {
    /** Whether the image loader, or the reader of its size, gave up on the picture. */
    var refused by mutableStateOf(false)
        private set

    /** Whether its file is on the device, looked up once it was [refused]. */
    var onDevice by mutableStateOf(false)

    val failed: Boolean get() = refused && onDevice

    /** The file has no picture in it that Android can read. */
    fun onUnreadable() {
        refused = true
    }

    /** The image loader gave up on the full picture with [result]. */
    fun onError(result: ErrorResult) {
        if (result.throwable !is TdlibFileImageException) refused = true
    }

    /** The full picture shows. */
    fun onShown() {
        refused = false
    }
}

/** The [PictureFailure] of [item]'s picture, whose file is looked up in [files]; a hidden one shows none. */
@Composable
internal fun rememberPictureFailure(
    item: MediaItem,
    files: ImmutableMap<Int, FileState>,
): PictureFailure {
    val failure = remember(item.media.fileId) { PictureFailure() }
    val sizes = LocalPictureSizes.current
    val path = (files[item.media.fileId] as? FileState.Downloaded)?.path?.takeUnless { item.isHidden }
    if (failure.refused) {
        LaunchedEffect(failure, sizes, path) { failure.onDevice = path != null && sizes.isOnDevice(path) }
    }
    return failure
}
