package dev.kyralabs.pingogram.feature.media.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.compose.asPainter
import coil3.decode.DataSource
import coil3.request.SuccessResult
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.PictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File

/**
 * [MediaPage] with [media], whose picture at rest is [atRest] as a load from disk gives it, its real size read from
 * the file in [files] and its regions read on [reads].
 */
@OptIn(ExperimentalCoilApi::class)
@Composable
internal fun ZoomablePage(
    media: ViewerMedia.Image,
    files: ImmutableMap<Int, FileState>,
    zoom: ZoomState,
    reads: CoroutineDispatcher,
    atRest: Bitmap,
) {
    val handler =
        AsyncImagePreviewHandler { _, request ->
            val image = atRest.asImage()
            val result = SuccessResult(image, request, dataSource = DataSource.DISK)
            AsyncImagePainter.State.Success(image.asPainter(request.context), result)
        }
    val item = MediaItem(1, media, UiText.Plain("Ada"), "today", MediaFixtures.text(""), isHidden = false)
    CompositionLocalProvider(
        LocalInspectionMode provides true,
        LocalAsyncImagePreviewHandler provides handler,
        LocalPictureSizes provides PictureSizes(Dispatchers.Unconfined),
        LocalRegionReads provides reads,
    ) {
        Box(Modifier.fillMaxSize()) {
            MediaPage(item, files, null, onTap = {}, onPlay = {}, videoSurface = {}, zoom = zoom)
        }
    }
}

/** The state of [file] on the device. */
internal fun onDevice(file: File): FileState = FileState.Downloaded(file.path, file.length())
