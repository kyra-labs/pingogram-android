package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PixelSize
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Prepares picked files for TDLib (`REQUIREMENTS.md` FR-C5, §6.2), in a new directory of [files] each, through the
 * [content] seam (the pickers' URIs) and the [media] seam (decoders):
 *
 * - **Copy**: the content is copied first, under its name, since TDLib needs a local path and the picker's grant may
 *   end. Files over TDLib's limit ([MAX_FILE_SIZE]) are refused before or while copying; empty ones too.
 * - **Photos** (images from the gallery or the camera): always decoded and written anew as a JPEG ([JPEG_QUALITY]),
 *   upright (EXIF orientation applied), at most [MAX_PHOTO_SIDE] pixels on the longer side and never enlarged
 *   ([photoPlan]). Writing anew drops the metadata, the location included; the copy with it is deleted at once.
 * - **Videos**: sent as they are, with their size as they play, their length and a JPEG still of at most
 *   [MAX_THUMBNAIL_SIDE] pixels.
 * - **Documents**: as they are, under their name, which TDLib takes from the path; a picture with a small copy of
 *   itself as its thumbnail ([pictureThumbnail]), made from the file as it is sent. From the gallery, what Android
 *   cannot decode as a photo or video (a GIF, a format it does not know) goes as a document too, unchanged.
 *
 * Blocking IO: call it on the IO dispatcher. Cancelling it stops a copy at the next buffer; a failed or cancelled
 * preparation leaves nothing behind.
 */
@Suppress("TooManyFunctions") // A function per kind of preparation, and the copying and directories they share.
internal class AttachmentPreparer(
    private val files: UploadFiles,
    private val content: ContentSource,
    private val media: MediaProcessor,
) {
    /**
     * The file at [uri] prepared as [kind] says; a photo at most [photoMaxSide] pixels on its longer side, with [edit]
     * applied to it ([editedImage]) unless the edit changes nothing.
     */
    suspend fun prepare(
        uri: String,
        kind: AttachmentKind,
        photoMaxSide: Int = MAX_PHOTO_SIDE,
        edit: PhotoEdit = PhotoEdit(),
    ): Outcome<Attachment> {
        val info = content.describe(uri)
        if ((info.size ?: 0) > MAX_FILE_SIZE) return Outcome.Failure(DomainError.FileTooLarge)
        return inNewDirectory { directory ->
            val copy = File(directory, safeFileName(info.displayName))
            when (val copied = copy(uri, copy)) {
                Copy.Unreadable -> {
                    Outcome.Failure(DomainError.FileUnavailable)
                }

                Copy.TooLarge -> {
                    Outcome.Failure(DomainError.FileTooLarge)
                }

                is Copy.Done -> {
                    val type = info.mimeType ?: mimeTypeOf(copy.name)
                    val image = type != GIF && type?.startsWith(IMAGE) == true
                    if (image && kind != AttachmentKind.Document && !edit.isIdentity) {
                        editedImage(copy, directory, kind, edit, photoMaxSide)
                    } else {
                        attachment(copy, copied.size, type, directory, kind, photoMaxSide)
                            ?.let { Outcome.Success(it) }
                            ?: Outcome.Failure(DomainError.FileUnavailable)
                    }
                }
            }
        }
    }

    /** The copied file [copy] of [size] bytes and MIME [type] as [kind] says; null when it cannot be prepared. */
    @Suppress("LongParameterList") // What prepare learnt about the file, and what it was asked for.
    private fun attachment(
        copy: File,
        size: Long,
        type: String?,
        directory: File,
        kind: AttachmentKind,
        photoMaxSide: Int,
    ): Attachment? {
        val document = {
            val thumbnail = media.pictureThumbnail(copy, type.orEmpty(), directory)
            Attachment.Document(copy.path, size, copy.name, type.orEmpty(), thumbnail)
        }
        return when {
            kind == AttachmentKind.Document || type == GIF -> document()
            type?.startsWith(IMAGE) == true -> image(copy, directory, kind, photoMaxSide, document)
            kind == AttachmentKind.Original -> document()
            type?.startsWith(VIDEO) == true -> video(copy, size, directory) ?: document()
            else -> document()
        }
    }

    /**
     * [photo], which [prepare] wrote, with [edit] applied, as a new photo in a directory of its own at most [maxSide]
     * pixels on its longer side; [photo] stays as it is. `DomainError.PhotoInvalid` when it cannot be read,
     * `DomainError.PhotoEditFailed` when there is no memory or room for the edited picture.
     */
    suspend fun edit(
        photo: Attachment.Photo,
        edit: PhotoEdit,
        maxSide: Int,
    ): Outcome<Attachment.Photo> =
        inNewDirectory { directory ->
            val target = File.createTempFile(PHOTO_PREFIX, JPEG_SUFFIX, directory)
            writeEdited(File(photo.path), edit, maxSide, target, JPEG_QUALITY)
                .map { Attachment.Photo(target.path, target.length(), it.width, it.height) }
        }

    /**
     * The picked image in [copy] with [edit] applied, written anew without metadata (`docs/adr/0054-photo-editor.md`):
     * a photo at most [photoMaxSide] pixels on its longer side or, without compression, a document at most
     * [EDITED_ORIGINAL_MAX_SIDE]. The copy, with its metadata, is deleted.
     */
    private suspend fun editedImage(
        copy: File,
        directory: File,
        kind: AttachmentKind,
        edit: PhotoEdit,
        photoMaxSide: Int,
    ): Outcome<Attachment> {
        val original = kind == AttachmentKind.Original
        val name = copy.nameWithoutExtension.ifEmpty { PHOTO_PREFIX } + JPEG_SUFFIX
        val target =
            if (original) {
                File(directory, "$ORIGINAL_DIRECTORY/$name").apply { parentFile?.mkdirs() }
            } else {
                File.createTempFile(PHOTO_PREFIX, JPEG_SUFFIX, directory)
            }
        val written =
            if (original) {
                writeEdited(copy, edit, EDITED_ORIGINAL_MAX_SIDE, target, ORIGINAL_JPEG_QUALITY)
            } else {
                writeEdited(copy, edit, photoMaxSide, target, JPEG_QUALITY)
            }
        copy.delete()
        return written.map { size ->
            if (original) {
                pictureDocument(target, directory)
            } else {
                Attachment.Photo(target.path, target.length(), size.width, size.height)
            }
        }
    }

    /** The image in [source] with [edit] applied, written to [target]: the edited picture's size, or why not. */
    private suspend fun writeEdited(
        source: File,
        edit: PhotoEdit,
        maxSide: Int,
        target: File,
        quality: Int,
    ): Outcome<PixelSize> {
        val image = media.imageInfo(source) ?: return Outcome.Failure(DomainError.PhotoInvalid)
        return when (val written = media.writeEditedPhoto(source, image, edit, maxSide, target, quality)) {
            is EditedPhoto.Written -> Outcome.Success(PixelSize(written.width, written.height))
            EditedPhoto.Unreadable -> Outcome.Failure(DomainError.PhotoInvalid)
            EditedPhoto.Failed -> Outcome.Failure(DomainError.PhotoEditFailed)
        }
    }

    /**
     * The photo in [file], which the camera app wrote, prepared like a photo from the gallery; [file] itself is left
     * as it is.
     */
    fun prepareCameraPhoto(file: File): Outcome<Attachment> {
        if (file.length() <= 0) return Outcome.Failure(DomainError.FileUnavailable)
        return inNewDirectory { directory ->
            photo(file, directory, deleteSource = false)?.let { Outcome.Success(it) }
                ?: Outcome.Failure(DomainError.FileUnavailable)
        }
    }

    /**
     * The video the camera app wrote into [file], moved into a new upload directory as a video to send; failing with
     * `DomainError.FileUnavailable` when it holds none, `DomainError.FileTooLarge` above the size limit.
     */
    fun prepareCameraVideo(file: File): Outcome<Attachment> {
        val size = file.length()
        return when {
            size <= 0 -> {
                Outcome.Failure(DomainError.FileUnavailable)
            }

            size > MAX_FILE_SIZE -> {
                Outcome.Failure(DomainError.FileTooLarge)
            }

            else -> {
                inNewDirectory { directory ->
                    val moved = File(directory, file.name)
                    val video = if (file.renameTo(moved)) video(moved, size, directory) else null
                    video?.let { Outcome.Success(it) } ?: Outcome.Failure(DomainError.FileUnavailable)
                }
            }
        }
    }

    /**
     * The image at [uri] as a static sticker ([stickerPlan]): upright, its longer side exactly [side] pixels, written
     * anew as a WebP with its transparency, so no metadata goes with it. Its path and size; `DomainError.PhotoInvalid`
     * for what Android cannot decode as an image.
     */
    suspend fun prepareSticker(
        uri: String,
        side: Int,
    ): Outcome<PreparedSticker> {
        val info = content.describe(uri)
        if ((info.size ?: 0) > MAX_FILE_SIZE) return Outcome.Failure(DomainError.FileTooLarge)
        return inNewDirectory { directory ->
            val copy = File(directory, safeFileName(info.displayName))
            when (copy(uri, copy)) {
                Copy.Unreadable -> {
                    Outcome.Failure(DomainError.FileUnavailable)
                }

                Copy.TooLarge -> {
                    Outcome.Failure(DomainError.FileTooLarge)
                }

                is Copy.Done -> {
                    val image = media.imageInfo(copy)
                    val target = File(directory, STICKER_NAME)
                    val plan = image?.let { stickerPlan(it.width, it.height, it.orientation, side) }
                    val written = plan != null && media.writeSticker(copy, plan, target) && target.length() > 0
                    copy.delete()
                    if (written) {
                        Outcome.Success(PreparedSticker(target.path, plan.width, plan.height))
                    } else {
                        Outcome.Failure(DomainError.PhotoInvalid)
                    }
                }
            }
        }
    }

    /**
     * Whether the image at [uri] has a pixel that is not fully opaque ([MediaProcessor.hasTransparentPixels]), read
     * from a copy in a new directory of [files], which is deleted at once; false when it cannot be read or decoded, is
     * empty or is over TDLib's limit.
     */
    suspend fun hasTransparency(uri: String): Boolean {
        val tooLarge = (content.describe(uri).size ?: 0) > MAX_FILE_SIZE
        val directory = if (tooLarge) null else newDirectoryOrNull()
        return directory != null &&
            try {
                val copy = File(directory, TRANSPARENCY_NAME)
                copy(uri, copy) is Copy.Done && media.hasTransparentPixels(copy)
            } finally {
                directory.deleteRecursively()
            }
    }

    private fun newDirectoryOrNull(): File? =
        try {
            files.newUploadDirectory()
        } catch (_: IOException) {
            null
        }

    /**
     * [block] with a new directory of [files], which is deleted unless [block] succeeds, also when it throws or is
     * cancelled.
     */
    private inline fun <T> inNewDirectory(block: (File) -> Outcome<T>): Outcome<T> {
        val directory =
            try {
                files.newUploadDirectory()
            } catch (_: IOException) {
                return Outcome.Failure(DomainError.FileUnavailable)
            }
        var prepared = false
        try {
            return block(directory).also { prepared = it is Outcome.Success }
        } finally {
            if (!prepared) directory.deleteRecursively()
        }
    }

    /** Copies the content at [uri] to [target], checking for cancellation after every buffer. */
    private suspend fun copy(
        uri: String,
        target: File,
    ): Copy {
        val input = content.open(uri) ?: return Copy.Unreadable
        return try {
            val size = input.use { source -> target.outputStream().use { sink -> source.copyAtMost(sink) } }
            when (size) {
                null -> Copy.TooLarge

                // TDLib refuses empty files ("File must be non-empty").
                0L -> Copy.Unreadable

                else -> Copy.Done(size)
            }
        } catch (_: IOException) {
            Copy.Unreadable
        }
    }

    /**
     * Copies this stream to [sink], checking for cancellation before every buffer: the number of bytes, or null as
     * soon as there are more than [MAX_FILE_SIZE].
     */
    private suspend fun InputStream.copyAtMost(sink: OutputStream): Long? {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = read(buffer)
            if (read < 0) return total
            total += read
            if (total > MAX_FILE_SIZE) return null
            sink.write(buffer, 0, read)
        }
    }

    /**
     * The image in [source] written anew into [directory] as the photo to send, at most [maxSide] pixels on its longer
     * side; null when it cannot be decoded. The source, which still has its metadata, is deleted once the photo is
     * written if [deleteSource].
     */
    private fun photo(
        source: File,
        directory: File,
        maxSide: Int = MAX_PHOTO_SIDE,
        deleteSource: Boolean = true,
    ): Attachment.Photo? {
        val image = media.imageInfo(source) ?: return null
        val plan = photoPlan(image.width, image.height, image.orientation, maxSide)
        val target = File.createTempFile(PHOTO_PREFIX, JPEG_SUFFIX, directory)
        return if (media.writePhoto(source, plan, target) && target.length() > 0) {
            if (deleteSource) source.delete()
            Attachment.Photo(target.path, target.length(), plan.width, plan.height)
        } else {
            target.delete()
            null
        }
    }

    /**
     * The picked image in [copy] as [kind] wants it: a photo (a document when Android cannot decode it, or when it is
     * longer than a photo may be, [MAX_PHOTO_ASPECT]), or without compression a document without its metadata
     * ([original]); null when its metadata cannot be taken out, so that nothing leaves with it.
     */
    private fun image(
        copy: File,
        directory: File,
        kind: AttachmentKind,
        photoMaxSide: Int,
        asItIs: () -> Attachment.Document,
    ): Attachment? {
        val info = media.imageInfo(copy) ?: return asItIs()
        return if (kind == AttachmentKind.Original || info.aspect > MAX_PHOTO_ASPECT) {
            original(copy, directory, info)?.let { pictureDocument(it, directory) }
        } else {
            photo(copy, directory, photoMaxSide) ?: asItIs()
        }
    }

    /** The JPEG [file], written without metadata, as a document with its thumbnail beside it in [directory]. */
    private fun pictureDocument(
        file: File,
        directory: File,
    ) = Attachment.Document(
        file.path,
        file.length(),
        file.name,
        JPEG_TYPE,
        media.pictureThumbnail(file, JPEG_TYPE, directory),
    )

    /**
     * The image in [copy], whose metadata it deletes, as a file without it in [directory]: a JPEG's image data as it
     * is, with its orientation; any other image written anew as a JPEG at its size, upright, at most
     * [ORIGINAL_MAX_SIDE]. Null when neither works.
     */
    private fun original(
        copy: File,
        directory: File,
        info: ImageInfo,
    ): File? {
        val name = copy.nameWithoutExtension.ifEmpty { PHOTO_PREFIX } + JPEG_SUFFIX
        val target = File(directory, "$ORIGINAL_DIRECTORY/$name").apply { parentFile?.mkdirs() }
        val written =
            media.copyJpegWithoutMetadata(copy, target) ||
                media.writePhoto(
                    source = copy,
                    plan = photoPlan(info.width, info.height, info.orientation, ORIGINAL_MAX_SIDE),
                    target = target,
                    quality = ORIGINAL_JPEG_QUALITY,
                )
        copy.delete()
        return target.takeIf { written && it.length() > 0 }
    }

    /** The video in [source] with its size, length and a still written into [directory]; null when unreadable. */
    private fun video(
        source: File,
        size: Long,
        directory: File,
    ): Attachment.Video? {
        val info = media.videoInfo(source) ?: return null
        val (width, height) = info.displaySize
        val (thumbnailWidth, thumbnailHeight) = fitWithin(width, height, MAX_THUMBNAIL_SIDE)
        val still = File.createTempFile(THUMBNAIL_PREFIX, JPEG_SUFFIX, directory)
        val thumbnail =
            if (media.writeVideoThumbnail(source, thumbnailWidth, thumbnailHeight, still) && still.length() > 0) {
                AttachmentThumbnail(still.path, thumbnailWidth, thumbnailHeight)
            } else {
                still.delete()
                null
            }
        return Attachment.Video(source.path, size, width, height, durationSeconds(info.durationMillis), thumbnail)
    }

    /** What came of copying a picked file. */
    private sealed interface Copy {
        data object Unreadable : Copy

        data object TooLarge : Copy

        data class Done(
            val size: Long,
        ) : Copy
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        const val PHOTO_PREFIX = "photo"
        const val STICKER_NAME = "sticker.webp"
        const val TRANSPARENCY_NAME = "image"

        /** Where a file sent without its metadata is written, so it keeps its own name beside the picked copy. */
        const val ORIGINAL_DIRECTORY = "original"
        const val THUMBNAIL_PREFIX = "thumbnail"
        const val JPEG_SUFFIX = ".jpg"
        const val GIF = "image/gif"
        const val JPEG_TYPE = "image/jpeg"
        const val IMAGE = "image/"
        const val VIDEO = "video/"
    }
}

/** The largest file TDLib sends: 4000 MB (td/telegram/files/FileLoaderUtils.cpp); Telegram may allow less. */
internal const val MAX_FILE_SIZE: Long = 4000L shl 20

/**
 * [displayName] as a file name in its own directory: path separators and control characters replaced, at most
 * [MAX_FILE_NAME_BYTES] bytes of UTF-8 with the extension kept, and [FALLBACK_FILE_NAME] when nothing is left.
 */
internal fun safeFileName(displayName: String?): String {
    val cleaned =
        displayName
            .orEmpty()
            .map { char -> if (char == '/' || char == '\\' || char.isISOControl()) '_' else char }
            .joinToString("")
            .trim()
    return when {
        cleaned.isEmpty() || cleaned.all { it == '.' } -> FALLBACK_FILE_NAME
        cleaned.toByteArray().size <= MAX_FILE_NAME_BYTES -> cleaned
        else -> shortened(cleaned)
    }
}

/** [name], longer than [MAX_FILE_NAME_BYTES] bytes of UTF-8, cut to them with its extension kept. */
private fun shortened(name: String): String {
    val extension = name.substringAfterLast('.', missingDelimiterValue = "").take(MAX_EXTENSION_LENGTH)
    val suffix = if (extension.isEmpty()) "" else ".$extension"
    var base = name.removeSuffix(suffix)
    while (base.isNotEmpty() && (base + suffix).toByteArray().size > MAX_FILE_NAME_BYTES) base = base.dropLast(1)
    return (base + suffix).ifBlank { FALLBACK_FILE_NAME }
}

/** A sticker [AttachmentPreparer.prepareSticker] wrote: its WebP at [path], [width] × [height] pixels, upright. */
internal data class PreparedSticker(
    val path: String,
    val width: Int,
    val height: Int,
)

/** The MIME type of a few common extensions of [fileName], for providers that tell none; null for others. */
internal fun mimeTypeOf(fileName: String): String? =
    when (fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "heic", "heif" -> "image/heif"
        "gif" -> "image/gif"
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "mkv" -> "video/x-matroska"
        else -> null
    }

/** A video's length in whole seconds, as Telegram counts it: rounded, and at least 1 for a video with any length. */
internal fun durationSeconds(millis: Long): Int =
    when {
        millis <= 0 -> 0
        else -> (millis / MILLIS_PER_SECOND.toDouble()).roundToInt().coerceAtLeast(1)
    }

private const val FALLBACK_FILE_NAME = "file"
private const val MAX_FILE_NAME_BYTES = 255
private const val MAX_EXTENSION_LENGTH = 16
private const val MILLIS_PER_SECOND = 1000
