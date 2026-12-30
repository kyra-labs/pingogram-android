package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntSize
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.request.ErrorResult
import dev.kyralabs.pingogram.core.domain.model.Document
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Thumbnail
import dev.kyralabs.pingogram.core.domain.model.ThumbnailFormat
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import dev.kyralabs.pingogram.feature.media.ui.zoom.LocalPictureSizes
import dev.kyralabs.pingogram.feature.media.ui.zoom.PictureSizes
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.IOException

/** The file of the preview's photo. */
private const val PICTURE_ID = 11

/** The preview's photo, with Share and Save, its full size at [file]. */
internal fun photoAt(file: File): MediaViewerUiState.Content =
    MediaPreviewData.withActions.copy(
        files = persistentMapOf(PICTURE_ID to FileState.Downloaded(file.path, 240_000)),
    )

/** [photoAt], sent as a file. */
internal fun filePictureAt(file: File): MediaViewerUiState.Content {
    val thumbnail = Thumbnail(ThumbnailFormat.Jpeg, 320, 240, FileRef(12, 9_000))
    val document = Document("engine.png", "image/png", null, thumbnail, FileRef(PICTURE_ID, 240_000))
    val media = MessageContent.Document(document, MediaFixtures.text("")).toViewerMedia()
    val photo = photoAt(file)
    return photo.copy(items = persistentListOf(photo.current.copy(media = checkNotNull(media))))
}

/** [content] with every picture failing to load with [error], as damaged ones do. */
@OptIn(ExperimentalCoilApi::class)
@Composable
internal fun DamagedPictures(
    error: Throwable = IOException("damaged"),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalInspectionMode provides true,
        LocalPictureSizes provides remember { PictureSizes(Dispatchers.Unconfined) { IntSize.Zero } },
        LocalAsyncImagePreviewHandler provides
            AsyncImagePreviewHandler { _, request ->
                AsyncImagePainter.State.Error(null, ErrorResult(null, request, error))
            },
        content = content,
    )
}
