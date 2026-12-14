package dev.kyralabs.pingogram.core.domain.model

import kotlinx.collections.immutable.ImmutableList

/**
 * A file on TDLib's own downloads list (`REQUIREMENTS.md` "Downloads", `docs/DESIGN_SYSTEM.md` §6 "Downloads"): one
 * the user downloaded with a tap, with the message it came with. Its progress is [FileState], read by [fileId].
 *
 * @property name the file's name, empty for a photo, a voice or a round video message, which have none.
 * @property size in bytes, TDLib's estimate while it does not know it, 0 when it knows neither.
 * @property onPhone the bytes of it on this device as the list was read: all of it once downloaded, what came so far
 *   while it downloads; what "Delete from phone" frees.
 * @property thumbnail the photo size or thumbnail to show beside it, null for kinds without one.
 * @property addedAt when it went on the list, [completedAt] when it finished (0 while it downloads), both Unix seconds.
 */
data class DownloadEntry(
    val fileId: Int,
    val chatId: Long,
    val messageId: Long,
    val kind: DownloadKind,
    val name: String,
    val mimeType: String,
    val size: Long,
    val onPhone: Long = 0,
    val thumbnail: FileRef?,
    val minithumbnail: Minithumbnail?,
    val addedAt: Long,
    val completedAt: Long,
    val isPaused: Boolean,
) {
    val isCompleted: Boolean get() = completedAt > 0

    override fun toString() = "DownloadEntry(fileId=$fileId, kind=$kind, completed=$isCompleted, paused=$isPaused)"
}

/** What a downloaded file is, as its message's content says. */
enum class DownloadKind { Photo, Video, Animation, Document, Audio, VoiceNote, VideoNote }

/** Which part of the list a page reads: what is still downloading (paused included) or what is downloaded. */
enum class DownloadsFilter { Downloading, Downloaded }

/** How many files of the list download now, are paused, and are downloaded. */
data class DownloadCounts(
    val active: Int = 0,
    val paused: Int = 0,
    val completed: Int = 0,
) {
    /** The files of [DownloadsFilter.Downloading]: those that download and those paused. */
    val downloading: Int get() = active + paused
}

/** A page of the list, newest first, with the counts of the whole list and where the next page starts (empty: none). */
data class DownloadsPage(
    val entries: ImmutableList<DownloadEntry>,
    val counts: DownloadCounts,
    val nextOffset: String,
)

/** A change of the list as TDLib reports it, each with the counts after it. */
sealed interface DownloadsChange {
    val counts: DownloadCounts

    data class Added(
        val entry: DownloadEntry,
        override val counts: DownloadCounts,
    ) : DownloadsChange

    /** File [fileId] finished ([completedAt] above 0), was paused or resumed. */
    data class Changed(
        val fileId: Int,
        val completedAt: Long,
        val isPaused: Boolean,
        override val counts: DownloadCounts,
    ) : DownloadsChange

    data class Removed(
        val fileId: Int,
        override val counts: DownloadCounts,
    ) : DownloadsChange
}
