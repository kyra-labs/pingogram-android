package dev.kyralabs.pingogram.core.domain.model

/**
 * A file the user picked to send (`REQUIREMENTS.md` FR-C5), copied into the app's private cache and prepared for
 * TDLib by `AttachmentRepository.prepare`: a photo downscaled and re-encoded, a video as it is with its size, length
 * and a thumbnail, any other file as a document. [path] is the copy, which TDLib uploads from; [size] its length in
 * bytes.
 *
 * `toString()` leaves out paths and names, which can be personal.
 */
sealed interface Attachment {
    val path: String
    val size: Long

    /** A JPEG of [width] × [height] pixels, upright (its EXIF orientation applied), without metadata. */
    data class Photo(
        override val path: String,
        override val size: Long,
        val width: Int,
        val height: Int,
    ) : Attachment {
        override fun toString() = "Photo(size=$size, width=$width, height=$height, …)"
    }

    /**
     * A video as it was picked: [width] × [height] as it plays (its rotation applied), [duration] in seconds, and a
     * still of it as [thumbnail]; null if none could be made.
     */
    data class Video(
        override val path: String,
        override val size: Long,
        val width: Int,
        val height: Int,
        val duration: Int,
        val thumbnail: AttachmentThumbnail?,
    ) : Attachment {
        override fun toString() = "Video(size=$size, width=$width, height=$height, duration=$duration, …)"
    }

    /**
     * Any file, sent as it is under its original [fileName]; [mimeType] may be empty when unknown. A picture has a
     * small copy of itself as [thumbnail]; null for any other file, and if none could be made.
     */
    data class Document(
        override val path: String,
        override val size: Long,
        val fileName: String,
        val mimeType: String,
        val thumbnail: AttachmentThumbnail? = null,
    ) : Attachment {
        override fun toString() = "Document(size=$size, mimeType=$mimeType, …)"
    }
}

/**
 * A JPEG in the app's cache, at most 320 pixels on its longer side, sent along with a file: a still of a video, or a
 * small copy of a picture sent as a file.
 */
data class AttachmentThumbnail(
    val path: String,
    val width: Int,
    val height: Int,
) {
    override fun toString() = "AttachmentThumbnail(width=$width, height=$height, …)"
}

/** How a picked file is sent. */
enum class AttachmentKind {
    /**
     * From the gallery or the camera: photos as photos and videos as videos, which group into an album; anything that
     * cannot be read as either (a GIF, an image Android cannot decode) as a document.
     */
    Media,

    /** From the file picker: every file as a document, as it is, also photos and videos. */
    Document,

    /**
     * From the gallery without compression: photos and videos as documents, so their pixels reach the other side as
     * they are. Photos still lose their metadata (location, camera) and stay upright: a JPEG keeps its image data byte
     * for byte, any other photo is written anew at its size.
     */
    Original,
}

/** What Telegram accepts with an attachment. */
object AttachmentLimits {
    /** The longest caption until TDLib reports its option `message_caption_length_max`: TDLib's own default. */
    const val CAPTION_LENGTH_MAX_DEFAULT = 1024
}

/**
 * A voice message the user recorded in the composer (`REQUIREMENTS.md` FR-C5), ready to send: the audio at [path] in
 * the app's cache (a file from `VoiceNoteRepository.newVoiceNoteFile`), [duration] in seconds, at least 1, and its
 * loudness as Telegram's 5-bit [waveform].
 *
 * `toString()` leaves out the path.
 */
data class RecordedVoiceNote(
    val path: String,
    val duration: Int,
    val waveform: Waveform,
) {
    override fun toString() = "RecordedVoiceNote(duration=$duration, $waveform, …)"
}

/**
 * Where a round video message is recorded (`docs/adr/0032-round-video-messages.md`): the MP4 file at [video], new and
 * empty, and the path for the JPEG still of its first frame ([thumbnail]), not created yet, both in one directory of
 * the app's upload cache made for them (`VideoNoteRepository.newVideoNoteFiles`).
 *
 * `toString()` leaves out the paths.
 */
data class VideoNoteFiles(
    val video: String,
    val thumbnail: String,
) {
    override fun toString() = "VideoNoteFiles(…)"
}

/**
 * A round video message the user recorded in the composer (`docs/adr/0032-round-video-messages.md`), ready to send:
 * the square MP4 at [path] in the app's cache (from [VideoNoteFiles]), [duration] in seconds (at least 1, at most 60),
 * [length] the side of its square in pixels, and the still of its first frame ([thumbnail]; null if none was made).
 *
 * `toString()` leaves out the path.
 */
data class RecordedVideoNote(
    val path: String,
    val duration: Int,
    val length: Int,
    val thumbnail: AttachmentThumbnail?,
) {
    override fun toString() = "RecordedVideoNote(duration=$duration, length=$length, …)"
}
