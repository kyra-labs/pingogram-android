package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.AttachmentLimits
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * What the composer's attach menu sends (`REQUIREMENTS.md` FR-C5): photos, videos and files the user picked, a photo
 * from the camera, the device's location, a contact and a poll, and the sticker panel's stickers; and cancelling an
 * upload in progress.
 *
 * Picked files are prepared first ([prepare]): copied into the app's private cache, where they stay readable after the
 * picker's read grant ends, and made ready for TDLib. Each copy then belongs to the caller until it is sent ([send]),
 * which hands it to TDLib, or [discard]ed. Copies TDLib has uploaded, or will never upload, are deleted by themselves.
 *
 * Every send fails with `DomainError.FloodWait`, `DomainError.Network` for a request that gets no answer in time,
 * `DomainError.FileTooLarge`, `DomainError.SendingNotAllowed`, or another `DomainError` when TDLib refuses it.
 * One function per kind of attachment (hence `TooManyFunctions`).
 */
@Suppress("TooManyFunctions")
interface AttachmentRepository {
    /**
     * The longest caption Telegram accepts from the user, in characters (`String.characterCount`), then every change:
     * TDLib's option `message_caption_length_max`, shorter than a message's text.
     */
    val captionLengthMax: Flow<Int> get() = flowOf(AttachmentLimits.CAPTION_LENGTH_MAX_DEFAULT)

    /**
     * Copies the file at [uri] (a `content://` URI a picker returned) into the app's cache and prepares it as [kind]
     * says, off the main thread. Fails with `DomainError.FileUnavailable` when it cannot be read; then nothing is left
     * behind, and neither is anything when the caller is cancelled.
     */
    suspend fun prepare(
        uri: String,
        kind: AttachmentKind,
    ): Outcome<Attachment>

    /**
     * The file at [uri] prepared as [prepare] does, with [edit] applied when it is a photo
     * (`docs/adr/0054-photo-editor.md`): written anew without metadata, as a photo or, without compression
     * ([AttachmentKind.Original]), as a document at most 4096 pixels on its longer side. Fails as [prepare] does, and
     * with `DomainError.PhotoEditFailed` when there is no memory or room for the edited picture.
     */
    suspend fun prepare(
        uri: String,
        kind: AttachmentKind,
        edit: PhotoEdit,
    ): Outcome<Attachment>

    /**
     * [photo], which [prepare] wrote, with [edit] applied, as a new photo of its own; [photo] stays as it is. Off the
     * main thread, and stopped when the caller is cancelled. Fails with `DomainError.PhotoInvalid` when [photo] cannot
     * be read, `DomainError.PhotoEditFailed` when there is no memory or room for the edited picture.
     */
    suspend fun edit(
        photo: Attachment.Photo,
        edit: PhotoEdit,
    ): Outcome<Attachment.Photo>

    /**
     * [edit], of the photo that [prepare] wrote at [photoPath], as a saved state keeps it: whole while it takes at most
     * [room] bytes ([savedSize]), otherwise in a file beside the photo, deleted with it. Whole, too, when that file
     * cannot be written. Off the main thread.
     */
    suspend fun savedEdit(
        photoPath: String,
        edit: PhotoEdit,
        room: Int,
    ): SavedPhotoEdit

    /**
     * The edit [saved] keeps. Off the main thread. Fails with `DomainError.FileUnavailable` when its file is gone, or
     * holds none this version can read.
     */
    suspend fun readEdit(saved: SavedPhotoEdit): Outcome<PhotoEdit>

    /**
     * A new, empty file in the app's cache for the camera app to write a photo into, by its path. Hand it over as a
     * content URI ([prepareCameraPhoto] after a photo was taken, [discardCameraFile] otherwise).
     */
    suspend fun newCameraFile(): Outcome<String>

    /**
     * The photo the camera app wrote into [path] (from [newCameraFile]) as a photo to send; the camera's file is then
     * deleted. Fails with `DomainError.FileUnavailable` when it holds no photo.
     */
    suspend fun prepareCameraPhoto(path: String): Outcome<Attachment>

    /** Like [newCameraFile], for the camera app to record a video into ([prepareCameraVideo] once it did). */
    suspend fun newCameraVideoFile(): Outcome<String>

    /**
     * The video the camera app recorded into [path] (from [newCameraVideoFile]) as a video to send, the camera's file
     * moved into a copy of its own. Fails with `DomainError.FileUnavailable` when it holds no video.
     */
    suspend fun prepareCameraVideo(path: String): Outcome<Attachment>

    /** Deletes [path], a file from [newCameraFile] or [newCameraVideoFile] with nothing to send. Returns at once. */
    fun discardCameraFile(path: String)

    /** Those of [attachments] whose copy is gone, as of a screen that comes back long after. Off the main thread. */
    suspend fun missing(attachments: List<Attachment>): List<Attachment>

    /** Deletes the copies of [attachments], which will not be sent. Returns at once. */
    fun discard(attachments: List<Attachment>)

    /**
     * The name and phone number of the contact at [uri], as the system's contact picker returned it, read while its
     * grant lasts. Fails with `DomainError.FileUnavailable` when it cannot be read or has no phone number.
     */
    suspend fun readContact(uri: String): Outcome<Contact>

    /**
     * Sends [attachments] to chat [chatId] as [options] say, replying as [replyTo] says if it is not null: photos and
     * videos grouped into albums, documents into albums of documents, at most ten messages each, in their order.
     * [caption] goes with the first photo or video, or with the last document. Succeeds once TDLib accepted every
     * message, which it then shows as being sent while it uploads. The copies of attachments that were not sent are
     * deleted; on success none are left to the caller.
     */
    suspend fun send(
        chatId: Long,
        attachments: List<Attachment>,
        caption: FormattedText,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
    ): Outcome<Unit>

    /** Sends [contact] to chat [chatId] as [options] say, replying as [replyTo] says if it is not null. */
    suspend fun sendContact(
        chatId: Long,
        contact: Contact,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
    ): Outcome<Unit>

    /**
     * Sends [location], the device's, to chat [chatId] as [options] say, replying as [replyTo] says if it is not
     * null: a point, not a live location, with its accuracy as far as Telegram takes it (up to 1.5 km).
     */
    suspend fun sendLocation(
        chatId: Long,
        location: DeviceLocation,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
    ): Outcome<Unit>

    /**
     * Sends [sticker], picked in the composer's sticker panel, to chat [chatId] as [options] say, replying as
     * [replyTo] says if it is not null. Telegram then puts it first among the recent stickers.
     */
    suspend fun sendSticker(
        chatId: Long,
        sticker: Sticker,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
    ): Outcome<Unit>

    /**
     * Whether the image at [uri], which a keyboard inserted, has transparent pixels, as a keyboard's sticker has and a
     * photo or a screenshot has not: read once, while the keyboard's grant on [uri] lasts, from a copy in the app's
     * cache, deleted at once. False when it cannot be read or decoded.
     */
    suspend fun isStickerImage(uri: String): Boolean

    /**
     * Sends the image at [uri], which a keyboard committed as a sticker, to chat [chatId] as a sticker of its own (in
     * no set), as [options] say, replying as [replyTo] says if it is not null. The image is copied at once, while the
     * keyboard's grant on [uri] lasts, then written anew, upright, as a WebP whose longer side is 512 pixels, its
     * transparency kept. `DomainError.PhotoInvalid` for what Android cannot decode as an image.
     */
    suspend fun sendStickerImage(
        chatId: Long,
        uri: String,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
    ): Outcome<Unit>

    /**
     * Sends one of Telegram's greeting stickers (td_api.tl `getGreetingStickers`, picked at random) to chat [chatId],
     * replying as [replyTo] says: the experimental look's "Wave" on a member's join message. [DomainError.NotFound]
     * when Telegram offers none.
     */
    suspend fun sendGreetingSticker(
        chatId: Long,
        replyTo: ReplyTarget,
        options: SendOptions = SendOptions(),
    ): Outcome<Unit>

    /**
     * Sends GIF [animation], one TDLib knows already (a saved GIF, a GIF search's result), to chat [chatId] as
     * [options] say, replying as [replyTo] says if it is not null, with [caption] below it, or above it with
     * [captionAbove]. Telegram then puts it first among the saved GIFs.
     */
    suspend fun sendAnimation(
        chatId: Long,
        animation: Animation,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
        caption: FormattedText? = null,
        captionAbove: Boolean = false,
    ): Outcome<Unit>

    /** Sends [poll] to chat [chatId] as [options] say, replying as [replyTo] says if it is not null. */
    suspend fun sendPoll(
        chatId: Long,
        poll: NewPoll,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
    ): Outcome<Unit>

    /**
     * Sends [checklist] to chat [chatId] as [options] say, replying as [replyTo] says if it is not null. Telegram
     * takes checklists from Telegram Premium subscribers only; it refuses the rest.
     */
    suspend fun sendChecklist(
        chatId: Long,
        checklist: NewChecklist,
        options: SendOptions = SendOptions(),
        replyTo: ReplyTarget? = null,
    ): Outcome<Unit>

    /**
     * Replaces the media of message [messageId] of chat [chatId] with [attachment], prepared as for sending
     * ([prepare]), with [caption] (an empty one removes it), above the media if [showCaptionAboveMedia] (td_api.tl
     * `editMessageMedia`). Succeeds once Telegram has the new media, after its upload: the message's content then
     * changes through TDLib's update. The attachment's copy is deleted once TDLib answered, whatever the answer; none
     * is left to the caller. Each message must be one TDLib lets edit its media (`MessageProperties.canEditMedia`); in
     * an album a photo or video replaces a photo or video, a file a file.
     */
    suspend fun editMedia(
        chatId: Long,
        messageId: Long,
        attachment: Attachment,
        caption: FormattedText,
        showCaptionAboveMedia: Boolean = false,
    ): Outcome<Unit>

    /**
     * Stops sending the messages [messageIds] of chat [chatId], which are still being sent, by deleting them: their
     * uploads stop and their copies are deleted.
     */
    suspend fun cancelUpload(
        chatId: Long,
        messageIds: List<Long>,
    ): Outcome<Unit>
}
