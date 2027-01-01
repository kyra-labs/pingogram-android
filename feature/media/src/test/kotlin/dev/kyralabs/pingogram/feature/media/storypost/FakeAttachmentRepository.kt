package dev.kyralabs.pingogram.feature.media.storypost

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.Contact
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.NewChecklist
import dev.kyralabs.pingogram.core.domain.model.NewPoll
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.savedSize
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository

/**
 * The picking screen's repository: it prepares every URI as a photo at the URI's own path ([onPrepare]), makes camera
 * files, edits photos ([onEdit]), and records what is discarded. Nothing is ever sent from the picking screen, so every
 * send fails.
 */
internal class FakeAttachmentRepository : AttachmentRepository {
    val prepared = mutableListOf<Pair<String, AttachmentKind>>()
    var onPrepare: suspend (String) -> Outcome<Attachment> = { uri -> Outcome.Success(photo(uri)) }
    var cameraFile: Outcome<String> = Outcome.Success(CAMERA_FILE)
    var onPrepareCameraPhoto: suspend (String) -> Outcome<Attachment> = { Outcome.Success(photo("camera.jpg")) }
    val discarded = mutableListOf<Attachment>()
    val discardedCameraFiles = mutableListOf<String>()

    /** The copies that are gone, by path. */
    val missingPaths = mutableSetOf<String>()

    override suspend fun prepare(
        uri: String,
        kind: AttachmentKind,
    ): Outcome<Attachment> {
        prepared += uri to kind
        return onPrepare(uri)
    }

    override suspend fun prepare(
        uri: String,
        kind: AttachmentKind,
        edit: PhotoEdit,
    ): Outcome<Attachment> = prepare(uri, kind)

    override suspend fun edit(
        photo: Attachment.Photo,
        edit: PhotoEdit,
    ): Outcome<Attachment.Photo> {
        edited += photo to edit
        return onEdit("${photo.path}.edited${edited.size}")
    }

    /** What was edited, and how; [onEdit] gets the path of each new photo. */
    val edited = mutableListOf<Pair<Attachment.Photo, PhotoEdit>>()
    var onEdit: suspend (String) -> Outcome<Attachment.Photo> = { path -> Outcome.Success(photo(path)) }

    /** The edits kept in files, by path. */
    val editFiles = mutableMapOf<String, PhotoEdit>()

    /** Whether no file can be written for a long edit, as with the storage full. */
    var editFilesFail = false

    override suspend fun savedEdit(
        photoPath: String,
        edit: PhotoEdit,
        room: Int,
    ): SavedPhotoEdit {
        if (edit.savedSize <= room || editFilesFail) return SavedPhotoEdit.Whole(edit)
        return SavedPhotoEdit.InFile("$photoPath.edit${editFiles.size}").also { editFiles[it.path] = edit }
    }

    override suspend fun readEdit(saved: SavedPhotoEdit): Outcome<PhotoEdit> =
        when (saved) {
            is SavedPhotoEdit.Whole -> saved.edit
            is SavedPhotoEdit.InFile -> editFiles[saved.path]
        }?.let { Outcome.Success(it) } ?: Outcome.Failure(DomainError.FileUnavailable)

    override suspend fun newCameraFile(): Outcome<String> = cameraFile

    override suspend fun newCameraVideoFile(): Outcome<String> = cameraFile

    override suspend fun prepareCameraVideo(path: String): Outcome<Attachment> =
        Outcome.Failure(DomainError.FileUnavailable)

    override suspend fun prepareCameraPhoto(path: String): Outcome<Attachment> = onPrepareCameraPhoto(path)

    override fun discardCameraFile(path: String) {
        discardedCameraFiles += path
    }

    override suspend fun missing(attachments: List<Attachment>): List<Attachment> =
        attachments.filter { it.path in missingPaths }

    override fun discard(attachments: List<Attachment>) {
        discarded += attachments
    }

    override suspend fun readContact(uri: String): Outcome<Contact> = notHere()

    override suspend fun send(
        chatId: Long,
        attachments: List<Attachment>,
        caption: FormattedText,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ): Outcome<Unit> = notHere()

    override suspend fun sendContact(
        chatId: Long,
        contact: Contact,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ): Outcome<Unit> = notHere()

    override suspend fun sendLocation(
        chatId: Long,
        location: DeviceLocation,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ): Outcome<Unit> = notHere()

    override suspend fun sendSticker(
        chatId: Long,
        sticker: Sticker,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ): Outcome<Unit> = notHere()

    override suspend fun isStickerImage(uri: String): Boolean = false

    override suspend fun sendStickerImage(
        chatId: Long,
        uri: String,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ): Outcome<Unit> = notHere()

    override suspend fun sendChecklist(
        chatId: Long,
        checklist: NewChecklist,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ): Outcome<Unit> = notHere()

    override suspend fun sendGreetingSticker(
        chatId: Long,
        replyTo: ReplyTarget,
        options: SendOptions,
    ): Outcome<Unit> = notHere()

    override suspend fun sendAnimation(
        chatId: Long,
        animation: Animation,
        options: SendOptions,
        replyTo: ReplyTarget?,
        caption: FormattedText?,
        captionAbove: Boolean,
    ): Outcome<Unit> = notHere()

    override suspend fun sendPoll(
        chatId: Long,
        poll: NewPoll,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ): Outcome<Unit> = notHere()

    override suspend fun editMedia(
        chatId: Long,
        messageId: Long,
        attachment: Attachment,
        caption: FormattedText,
        showCaptionAboveMedia: Boolean,
    ): Outcome<Unit> = notHere()

    override suspend fun cancelUpload(
        chatId: Long,
        messageIds: List<Long>,
    ): Outcome<Unit> = notHere()

    private fun <T> notHere(): Outcome<T> = Outcome.Failure(DomainError.Unknown(0, "not used by the picking screen"))

    companion object {
        const val CAMERA_FILE = "camera/1.jpg"

        fun photo(path: String) = Attachment.Photo(path, size = 1_000, width = 1080, height = 1920)

        fun video(path: String) =
            Attachment.Video(path, size = 5_000, width = 1080, height = 1920, duration = 14, thumbnail = null)
    }
}
