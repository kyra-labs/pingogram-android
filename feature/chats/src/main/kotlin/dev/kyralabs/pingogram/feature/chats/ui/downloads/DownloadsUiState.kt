package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.FileState
import kotlinx.collections.immutable.ImmutableList

/**
 * The Downloads page (`REQUIREMENTS.md` "Downloads", `docs/DESIGN_SYSTEM.md` §6 "Downloads"): the part of TDLib's
 * downloads list chosen with the filter chips ([filter]), the list's [counts] and that part's [list].
 */
@Immutable
data class DownloadsUiState(
    val filter: DownloadsFilter = DownloadsFilter.Downloading,
    val counts: DownloadCounts = DownloadCounts(),
    val list: DownloadsList = DownloadsList.Loading,
) {
    /** "Pause all" while anything downloads, "Resume all" once everything left is paused, else neither. */
    val bulkAction: BulkAction?
        get() =
            when {
                counts.active > 0 -> BulkAction.PauseAll
                counts.paused > 0 -> BulkAction.ResumeAll
                else -> null
            }
}

/** The top bar's action on every download of the list. */
enum class BulkAction { PauseAll, ResumeAll }

/** The chosen part of the list. */
@Immutable
sealed interface DownloadsList {
    /** Its first page is loading. */
    data object Loading : DownloadsList

    /** Its first page could not be loaded: [error] is why. */
    data class Failed(
        val error: DomainError,
    ) : DownloadsList

    /** It has no files. */
    data object Empty : DownloadsList

    /** Its [rows] loaded so far, newest first; [hasMore] while more follow. */
    data class Content(
        val rows: ImmutableList<DownloadRow>,
        val hasMore: Boolean,
    ) : DownloadsList {
        override fun toString() = "Content(rows=${rows.size}, hasMore=$hasMore)"
    }
}

/**
 * A file of the list as its row shows it: the [entry], its chat's [chatTitle] (empty until known), while it downloads
 * its [state] (null until known), once downloaded when it finished ([finished], worded as the chat list's times).
 */
@Immutable
data class DownloadRow(
    val entry: DownloadEntry,
    val chatTitle: String,
    val state: FileState?,
    val finished: String,
) {
    val fileId: Int get() = entry.fileId
}

/** What the user does on the Downloads page, sent to `DownloadsViewModel.onEvent`. */
sealed interface DownloadsEvent {
    /** A filter chip was chosen. */
    data class ShowFilter(
        val filter: DownloadsFilter,
    ) : DownloadsEvent

    /** The last rows show: the next page loads. */
    data object ShowMore : DownloadsEvent

    /** "Try again" after the first page failed. */
    data object Retry : DownloadsEvent

    /** A row was tapped: its message opens in its chat. */
    data class Open(
        val row: DownloadRow,
    ) : DownloadsEvent

    /** A row's pause or resume button: file [fileId] pauses ([paused]) or resumes. */
    data class SetPaused(
        val fileId: Int,
        val paused: Boolean,
    ) : DownloadsEvent

    /** The top bar's [BulkAction]. */
    data class Bulk(
        val action: BulkAction,
    ) : DownloadsEvent

    /** The "Automatic download" row. */
    data object OpenAutomaticDownload : DownloadsEvent
}

/** One-off effects of `DownloadsViewModel`, handled by the page once each. */
sealed interface DownloadsEffect {
    /** Opens message [messageId] in chat [chatId], highlighted. */
    data class OpenMessage(
        val chatId: Long,
        val messageId: Long,
    ) : DownloadsEffect

    /** Opens Data and storage → Automatic download. */
    data object OpenAutomaticDownload : DownloadsEffect

    /** An action failed: [error] is why, for a snackbar. */
    data class Failed(
        val error: DomainError,
    ) : DownloadsEffect
}
