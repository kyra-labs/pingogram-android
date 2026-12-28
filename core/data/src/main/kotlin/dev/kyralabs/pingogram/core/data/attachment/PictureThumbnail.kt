package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * A small copy of the picture in [picture], a file of MIME [type] about to be sent as a document, written into
 * [directory]: a JPEG without metadata, upright as the picture shows, the whole picture within [MAX_THUMBNAIL_SIDE]
 * ([photoPlan], so a very long one is very thin). Null for a type not in [THUMBNAIL_TYPES] (a GIF, which plays, or
 * HEIF), for what can't be decoded or written, and for one of [MAX_THUMBNAIL_BYTES] or more.
 */
internal fun MediaProcessor.pictureThumbnail(
    picture: File,
    type: String,
    directory: File,
): AttachmentThumbnail? {
    val info = if (type.lowercase(Locale.ROOT) in THUMBNAIL_TYPES) imageInfo(picture) else null
    val target = info?.let { newThumbnailFile(directory) } ?: return null
    val plan = photoPlan(info.width, info.height, info.orientation, MAX_THUMBNAIL_SIDE)
    val written = writePhoto(picture, plan, target, THUMBNAIL_QUALITY) && target.length() in 1 until MAX_THUMBNAIL_BYTES
    if (!written) target.delete()
    return if (written) AttachmentThumbnail(target.path, plan.width, plan.height) else null
}

private fun newThumbnailFile(directory: File): File? =
    try {
        File.createTempFile(THUMBNAIL_PREFIX, THUMBNAIL_SUFFIX, directory)
    } catch (_: IOException) {
        null
    }

/** The picture types a thumbnail is made for: the still ones the app's own viewer opens. */
private val THUMBNAIL_TYPES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/bmp")

/** A thumbnail must be smaller than this: 200 KB (td_api.tl `inputThumbnail`). */
internal const val MAX_THUMBNAIL_BYTES = 200_000L

private const val THUMBNAIL_QUALITY = 80
private const val THUMBNAIL_PREFIX = "thumbnail"
private const val THUMBNAIL_SUFFIX = ".jpg"
