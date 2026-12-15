package dev.kyralabs.pingogram.feature.chats.ui.preview

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.DownloadKind.Audio
import dev.kyralabs.pingogram.core.domain.model.DownloadKind.Document
import dev.kyralabs.pingogram.core.domain.model.DownloadKind.Photo
import dev.kyralabs.pingogram.core.domain.model.DownloadKind.Video
import dev.kyralabs.pingogram.core.domain.model.DownloadKind.VoiceNote
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.feature.chats.ui.downloads.DownloadRow
import dev.kyralabs.pingogram.feature.chats.ui.downloads.DownloadsConfirm
import dev.kyralabs.pingogram.feature.chats.ui.downloads.DownloadsList
import dev.kyralabs.pingogram.feature.chats.ui.downloads.DownloadsSelectionState
import dev.kyralabs.pingogram.feature.chats.ui.downloads.DownloadsUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf

/** The Downloads page's states, named, for its previews and screenshot tests. */
internal class DownloadsPreviewStates : PreviewParameterProvider<DownloadsUiState> {
    private val states =
        listOf(
            "Downloading" to downloading,
            "Downloaded" to downloaded,
            "Loading" to DownloadsUiState(list = DownloadsList.Loading),
            "Nothing downloading" to DownloadsUiState(list = DownloadsList.Empty),
            "Failed" to DownloadsUiState(list = DownloadsList.Failed(DomainError.Network)),
            "Deleting" to downloaded.copy(confirm = DownloadsConfirm.Selected(2, 2_580_000, deleteFromPhone = true)),
            "Clearing downloaded" to downloaded.copy(confirm = DownloadsConfirm.ClearDownloaded(3, 3_440_000)),
            "Selecting" to selecting,
        )

    override val values: Sequence<DownloadsUiState> = states.asSequence().map { it.second }

    override fun getDisplayName(index: Int): String = states[index].first

    companion object {
        private val counts = DownloadCounts(active = 2, paused = 1, completed = 3)

        /** File [id] of [chat], [size] bytes: downloading [downloaded] of them, or downloaded at [finished]. */
        private fun row(
            id: Int,
            kind: DownloadKind,
            name: String,
            chat: String,
            size: Long,
            downloaded: Long = size,
            finished: String = "",
            isPaused: Boolean = false,
        ): DownloadRow {
            val done = finished.isNotEmpty()
            val entry =
                DownloadEntry(
                    fileId = id,
                    chatId = id.toLong(),
                    messageId = 1,
                    kind = kind,
                    name = name,
                    mimeType = "",
                    size = size,
                    onPhone = downloaded,
                    thumbnail = null,
                    minithumbnail = null,
                    addedAt = 1,
                    completedAt = if (done) 2 else 0,
                    isPaused = isPaused,
                )
            val state = if (done) null else FileState.Downloading(downloaded, size, isActive = !isPaused)
            return DownloadRow(entry, chat, state, finished)
        }

        /** Three files downloading, one of them paused. */
        val downloading =
            DownloadsUiState(
                filter = DownloadsFilter.Downloading,
                counts = counts,
                list =
                    DownloadsList.Content(
                        persistentListOf(
                            row(1, Document, "Engine notes, second draft.pdf", "Ada Lovelace", 4_500_000, 1_200_000),
                            row(2, Video, "", "Analytical Society", 48_000_000, 36_000_000),
                            row(3, Audio, "Lecture 3.mp3", "Charles Babbage", 12_000_000, 3_000_000, isPaused = true),
                        ),
                        hasMore = false,
                    ),
            )

        /** Two of the downloading files selected, one running and one paused. */
        val selecting =
            downloading.copy(
                selection = DownloadsSelectionState(persistentSetOf(1, 3), canPause = true, canResume = true),
            )

        /** Three downloaded files. */
        val downloaded =
            DownloadsUiState(
                filter = DownloadsFilter.Downloaded,
                counts = counts.copy(active = 0, paused = 0),
                list =
                    DownloadsList.Content(
                        persistentListOf(
                            row(4, Photo, "", "Ada Lovelace", 2_400_000, finished = "14:02"),
                            row(5, VoiceNote, "", "Charles Babbage", 180_000, finished = "Yesterday"),
                            row(6, Document, "Report.pdf", "Analytical Society", 860_000, finished = "Mon"),
                        ),
                        hasMore = false,
                    ),
            )
    }
}
