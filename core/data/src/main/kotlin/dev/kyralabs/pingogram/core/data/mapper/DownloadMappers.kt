package dev.kyralabs.pingogram.core.data.mapper

import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import org.drinkless.tdlib.TdApi

internal fun TdApi.DownloadedFileCounts?.toDownloadCounts(): DownloadCounts =
    if (this == null) DownloadCounts() else DownloadCounts(activeCount, pausedCount, completedCount)

/** The entry of a file on TDLib's downloads list, or null when its message holds no file of that id. */
internal fun TdApi.FileDownload.toDownloadEntry(): DownloadEntry? {
    val message = message
    val file = message?.content?.downloadedFile(fileId) ?: return null
    return DownloadEntry(
        fileId = fileId,
        chatId = message.chatId,
        messageId = message.id,
        kind = file.kind,
        name = file.name,
        mimeType = file.mimeType,
        size = file.file.toFileRef().size,
        onPhone = file.file.local?.downloadedSize ?: 0L,
        thumbnail = file.thumbnail?.toFileRef(),
        minithumbnail = file.minithumbnail?.toMinithumbnail(),
        addedAt = addDate.toLong(),
        completedAt = completeDate.toLong(),
        isPaused = isPaused,
    )
}

/** What a message's content says about one of its files. */
private class DownloadedFile(
    val file: TdApi.File,
    val kind: DownloadKind,
    val name: String = "",
    val mimeType: String,
    val thumbnail: TdApi.File? = null,
    val minithumbnail: TdApi.Minithumbnail? = null,
)

/** The content's file of id [fileId] (for a photo, any of its sizes), or null. */
private fun TdApi.MessageContent.downloadedFile(fileId: Int): DownloadedFile? =
    when (this) {
        is TdApi.MessagePhoto -> photo.downloadedSize(fileId)
        is TdApi.MessageVideo -> video.downloaded()
        is TdApi.MessageAnimation -> animation.downloaded()
        is TdApi.MessageDocument -> document.downloaded()
        is TdApi.MessageAudio -> audio.downloaded()
        is TdApi.MessageVoiceNote -> voiceNote.downloaded()
        is TdApi.MessageVideoNote -> videoNote.downloaded()
        else -> null
    }?.takeIf { it.file.id == fileId }

private fun TdApi.Video.downloaded() =
    DownloadedFile(video, DownloadKind.Video, fileName, mimeType, thumbnail?.file, minithumbnail)

private fun TdApi.Animation.downloaded() =
    DownloadedFile(animation, DownloadKind.Animation, fileName, mimeType, thumbnail?.file, minithumbnail)

private fun TdApi.Document.downloaded() =
    DownloadedFile(document, DownloadKind.Document, fileName, mimeType, thumbnail?.file, minithumbnail)

private fun TdApi.Audio.downloaded() =
    DownloadedFile(audio, DownloadKind.Audio, fileName, mimeType, albumCoverThumbnail?.file, albumCoverMinithumbnail)

private fun TdApi.VoiceNote.downloaded() = DownloadedFile(voice, DownloadKind.VoiceNote, mimeType = mimeType)

private fun TdApi.VideoNote.downloaded() =
    DownloadedFile(video, DownloadKind.VideoNote, "", VIDEO_NOTE_MIME_TYPE, thumbnail?.file, minithumbnail)

/** The photo's size of file [fileId], shown by its smallest size. */
private fun TdApi.Photo.downloadedSize(fileId: Int): DownloadedFile? {
    val size = sizes.firstOrNull { it.photo.id == fileId } ?: return null
    val smallest = sizes.minBy { it.width.toLong() * it.height }
    return DownloadedFile(size.photo, DownloadKind.Photo, "", PHOTO_MIME_TYPE, smallest.photo, minithumbnail)
}

/** Telegram's photos are JPEG, round video messages MP4: td_api.tl gives neither a MIME type. */
private const val PHOTO_MIME_TYPE = "image/jpeg"
private const val VIDEO_NOTE_MIME_TYPE = "video/mp4"
