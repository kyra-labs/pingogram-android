package dev.kyralabs.pingogram.feature.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.core.domain.repository.DownloadsFolderRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Data and storage's folder for "Save to Downloads" and its gallery switch ([DownloadsFolderRepository],
 * `docs/DESIGN_SYSTEM.md` §6 "Downloads", "Folder and gallery"): null until read, then the folder; a change that
 * cannot be made is an error.
 */
@HiltViewModel
class DownloadsFolderViewModel
    @Inject
    constructor(
        private val repository: DownloadsFolderRepository,
    ) : ViewModel() {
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
