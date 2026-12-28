package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

// Fakes of the Android seams of attachment preparation, so it runs on the JVM.

/** Picked content by URI: what the provider tells about it, its bytes, and phone contacts. */
internal class FakeContentSource : ContentSource {
    val files = mutableMapOf<String, Pair<ContentInfo, ByteArray>>()
    val contacts = mutableMapOf<String, PhoneContact>()

    /** What [open] returns instead of the bytes, e.g. a stream that fails or never ends. */
    var openOverride: ((String) -> InputStream?)? = null

    fun add(
        uri: String,
        name: String?,
        mimeType: String?,
        bytes: ByteArray = byteArrayOf(1, 2, 3),
        size: Long? = bytes.size.toLong(),
    ) {
        files[uri] = ContentInfo(name, size, mimeType) to bytes
    }

    override fun describe(uri: String): ContentInfo = files[uri]?.first ?: ContentInfo(null, null, null)

    override fun open(uri: String): InputStream? =
        openOverride?.invoke(uri) ?: files[uri]?.second?.let(::ByteArrayInputStream)

    override fun phoneContact(uri: String): PhoneContact? = contacts[uri]
}

/**
 * Images, videos and songs by file content: [images], [videos] and [songs] map the first byte of a file to what it
 * decodes as; other files are none of them. Written photos and thumbnails hold [writtenBytes] (photos [photoBytes]);
 * [plans] records each photo's plan.
 */
internal class FakeMediaProcessor : MediaProcessor {
    val images = mutableMapOf<Byte, ImageInfo>()
    val videos = mutableMapOf<Byte, VideoInfo>()
    val songs = mutableMapOf<Byte, AudioInfo>()
    var canWritePhotos = true
    var canWriteThumbnails = true
    val plans = mutableListOf<PhotoPlan>()
    val qualities = mutableListOf<Int>()
    val thumbnails = mutableListOf<Pair<Int, Int>>()

    /** What [writePhoto] writes. */
    var photoBytes = writtenBytes

    /** Run by [writePhoto] before it writes, e.g. to cancel. */
    var onWritePhoto: () -> Unit = {}

    /** Each [writePhoto]'s source and target. */
    val photoWrites = mutableListOf<Pair<File, File>>()

    /** What each [writePhoto]'s source held then. */
    val photoSources = mutableListOf<List<Byte>>()

    /** The files [imageInfo] read. */
    val imagesRead = mutableListOf<File>()

    /** The first bytes of the files that are JPEGs, which [copyJpegWithoutMetadata] copies. */
    val jpegs = mutableSetOf<Byte>()

    override fun imageInfo(file: File): ImageInfo? {
        imagesRead += file
        return images[file.firstByte()]
    }

    override fun writePhoto(
        source: File,
        plan: PhotoPlan,
        target: File,
        quality: Int,
    ): Boolean {
        plans += plan
        qualities += quality
        photoWrites += source to target
        photoSources += source.readBytes().toList()
        onWritePhoto()
        if (!canWritePhotos) return false
        target.writeBytes(photoBytes)
        return true
    }

    /** The plans of the stickers written. */
    val stickerPlans = mutableListOf<PhotoPlan>()

    override fun writeSticker(
        source: File,
        plan: PhotoPlan,
        target: File,
    ): Boolean {
        stickerPlans += plan
        if (!canWritePhotos) return false
        target.writeBytes(writtenBytes)
        return true
    }

    override fun copyJpegWithoutMetadata(
        source: File,
        target: File,
    ): Boolean {
        if (source.firstByte() !in jpegs) return false
        target.writeBytes(strippedBytes)
        return true
    }

    /** What [writeEditedPhoto] answers, writing [writtenBytes] when it is written. */
    var edited: EditedPhoto = EditedPhoto.Written(1200, 900)

    /** Each edit [writeEditedPhoto] applied, with its longer side and its quality. */
    val edits = mutableListOf<Triple<PhotoEdit, Int, Int>>()

    override suspend fun writeEditedPhoto(
        source: File,
        info: ImageInfo,
        edit: PhotoEdit,
        maxSide: Int,
        target: File,
        quality: Int,
    ): EditedPhoto {
        edits += Triple(edit, maxSide, quality)
        if (edited is EditedPhoto.Written) target.writeBytes(writtenBytes)
        return edited
    }

    /** The first bytes of the files [hasTransparentPixels] finds transparent. */
    val transparent = mutableSetOf<Byte>()

    /** The files [hasTransparentPixels] looked at, while they were there. */
    val transparencyChecked = mutableListOf<File>()

    override fun hasTransparentPixels(file: File): Boolean {
        transparencyChecked += file
        return file.firstByte() in transparent
    }

    override fun videoInfo(file: File): VideoInfo? = videos[file.firstByte()]

    override fun writeVideoThumbnail(
        source: File,
        width: Int,
        height: Int,
        target: File,
    ): Boolean {
        thumbnails += width to height
        if (!canWriteThumbnails) return false
        target.writeBytes(writtenBytes)
        return true
    }

    override fun audioInfo(file: File): AudioInfo? = songs[file.firstByte()]

    private fun File.firstByte(): Byte? = readBytes().firstOrNull()

    companion object {
        val writtenBytes = ByteArray(10) { 7 }
        val strippedBytes = ByteArray(12) { 8 }
    }
}
