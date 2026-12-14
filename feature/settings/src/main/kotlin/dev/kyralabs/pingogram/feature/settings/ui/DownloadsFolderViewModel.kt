package dev.kyralabs.pingogram.feature.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.common.result.onSuccess
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.domain.repository.DownloadsFolderRepository
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Data and storage's "Downloads" group (`docs/DESIGN_SYSTEM.md` §6 "Downloads"): the counts of the Downloads page's
 * list for its first row ([DownloadsRepository]), null until read, then following its changes; and the folder for
 * "Save to Downloads" and its gallery switch ([DownloadsFolderRepository], "Folder and gallery"), null until read, then
 * the folder, where a change that cannot be made is an error.
 */
@HiltViewModel
class DownloadsFolderViewModel
    @Inject
    constructor(
        private val repository: DownloadsFolderRepository,
        private val downloads: DownloadsRepository,
    ) : ViewModel() {
        val counts: StateFlow<DownloadCounts?> =
            channelFlow {
                // Changes count from when they are collected; the first page only says what came before them.
                var changed = false
                launch(start = CoroutineStart.UNDISPATCHED) {
                    downloads.changes.collect { change ->
                        changed = true
                        send(change.counts)
                    }
                }
                downloads.page(DownloadsFilter.Downloading, limit = 1).onSuccess { if (!changed) send(it.counts) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

        val folder: StateFlow<DownloadsFolder?> =
            repository.folder.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

        private val errorChannel = Channel<DomainError>(Channel.BUFFERED)
        val errors: Flow<DomainError> = errorChannel.receiveAsFlow()

        fun onEvent(event: DownloadsFolderEvent) {
            viewModelScope.launch {
                when (event) {
                    is DownloadsFolderEvent.Choose -> repository.choose(event.treeUri)
                    DownloadsFolderEvent.UseDefault -> repository.useDefault()
                    is DownloadsFolderEvent.SetKeepsOutOfGallery -> repository.setKeepsOutOfGallery(event.keep)
                }.onFailure { errorChannel.trySend(it) }
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** What the "Downloads" group asks of [DownloadsFolderViewModel]. */
sealed interface DownloadsFolderEvent {
    /** Save into folder [treeUri], just picked in the system folder picker. */
    data class Choose(
        val treeUri: String,
    ) : DownloadsFolderEvent

    /** Save into Download/Pingogram again. */
    data object UseDefault : DownloadsFolderEvent

    /** Keep the chosen folder's pictures and videos out of the gallery, or not. */
    data class SetKeepsOutOfGallery(
        val keep: Boolean,
    ) : DownloadsFolderEvent
}
