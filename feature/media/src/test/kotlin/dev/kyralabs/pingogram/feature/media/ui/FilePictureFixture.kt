package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.domain.model.Document
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Thumbnail
import dev.kyralabs.pingogram.core.domain.model.ThumbnailFormat

/** The file of [filePicture]. */
internal const val FILE_PICTURE_ID = 9

/** The thumbnail of [filePicture]. */
internal const val FILE_PICTURE_THUMBNAIL_ID = 2

/** A tall PNG sent as a file, with a thumbnail of 29 × 320: a shape a little off the file's own. */
internal fun filePicture(): ViewerMedia.Image {
    val thumbnail = Thumbnail(ThumbnailFormat.Jpeg, 29, 320, FileRef(FILE_PICTURE_THUMBNAIL_ID, 900))
    val document = Document("picture", "image/png", null, thumbnail, FileRef(FILE_PICTURE_ID, 4_000_000))
    return MessageContent.Document(document, MediaFixtures.text("")).toViewerMedia() as ViewerMedia.Image
}
