package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Folder tabs page shows: nothing until the settings are read, then them and the drawing's folders. */
@Immutable
sealed interface FolderTabsUiState {
    data object Loading : FolderTabsUiState

    /**
     * The folder tabs' [settings], the user's first [folders], which the drawing names (empty without folders), and
     * whether the drawing holds still as stickers do while power saving ([stillDrawing]).
     */
    data class Content(
        val settings: ChatListSettings,
        val folders: ImmutableList<SampleFolder> = persistentListOf(),
        val stillDrawing: Boolean = false,
    ) : FolderTabsUiState {
        /** What the drawing shows of [settings]. */
        val sample: FolderTabsSampleState
            get() =
                FolderTabsSampleState(
                    style = settings.folderTabStyle,
                    editButton = settings.showEditFoldersButton,
                    atBottom = settings.folderTabsAtBottom,
                    counters = settings.showFolderTabCounters,
                    folders = folders,
                    still = stillDrawing,
                )
    }
}

/** What the user changes on the Folder tabs page, handled by [FolderTabsViewModel.onEvent]. */
sealed interface FolderTabsEvent {
    /** A "Folder tabs" style picked. */
    data class SetStyle(
        val style: FolderTabStyle,
    ) : FolderTabsEvent

    /** "Edit folders button" turned on or off. */
    data class SetShowEditButton(
        val show: Boolean,
    ) : FolderTabsEvent

    /** "Show tabs at bottom" turned on or off. */
    data class SetAtBottom(
        val atBottom: Boolean,
    ) : FolderTabsEvent

    /** "Unread counters" turned on or off. */
    data class SetShowCounters(
        val show: Boolean,
    ) : FolderTabsEvent

    /** "Include muted chats" in the counters turned on or off. */
    data class SetCountersIncludeMuted(
        val include: Boolean,
    ) : FolderTabsEvent
}

/** One-off side effects of [FolderTabsViewModel], handled once by its route. */
sealed interface FolderTabsEffect {
    /** A setting could not be saved, shown in a snackbar. */
    data class ShowError(
        val error: DomainError,
    ) : FolderTabsEffect
}

/**
 * The Folder tabs page (owner decision 2026-12-28): the folder tabs' settings, kept on this phone
 * ([ChatListSettingsRepository], under the keys they always had), the user's first folders for the page's drawing, and
 * saving each change; one that cannot be saved does not show, and says so in a snackbar.
 */
@HiltViewModel
class FolderTabsViewModel
    @Inject
    constructor(
        private val chatListSettingsRepository: ChatListSettingsRepository,
        chatRepository: ChatRepository,
        powerSaving: PowerSavingPolicy,
    ) : ViewModel() {
        val uiState: StateFlow<FolderTabsUiState> =
            combine(
                chatListSettingsRepository.settings,
                chatRepository.folders,
                powerSaving.inEffect,
            ) { settings, folders, saving ->
                val drawn = folders.take(SAMPLE_FOLDERS).map { SampleFolder(it.title.text, it.iconName) }
                FolderTabsUiState.Content(settings, drawn.toImmutableList(), saving.stillStickers)
            }.stateIn(viewModelScope, SharingStarted.Eagerly, FolderTabsUiState.Loading)

        private val effectChannel = Channel<FolderTabsEffect>(Channel.BUFFERED)
        val effects: Flow<FolderTabsEffect> = effectChannel.receiveAsFlow()

        fun onEvent(event: FolderTabsEvent) {
            viewModelScope.launch {
                val saved =
                    with(chatListSettingsRepository) {
                        when (event) {
                            is FolderTabsEvent.SetStyle -> {
                                setFolderTabStyle(event.style)
                            }

                            is FolderTabsEvent.SetShowEditButton -> {
                                setShowEditFoldersButton(event.show)
                            }

                            is FolderTabsEvent.SetAtBottom -> {
                                setFolderTabsAtBottom(event.atBottom)
                            }

                            is FolderTabsEvent.SetShowCounters -> {
                                setShowFolderTabCounters(event.show)
                            }

                            is FolderTabsEvent.SetCountersIncludeMuted -> {
                                setFolderTabCountersIncludeMuted(
                                    event.include,
                                )
                            }
                        }
                    }
                val error = (saved as? Outcome.Failure)?.error
                if (error != null &&
                    error != DomainError.Silent
                ) {
                    effectChannel.trySend(FolderTabsEffect.ShowError(error))
                }
            }
        }

        private companion object {
            /** The folders the drawing has room for beside "All chats". */
            const val SAMPLE_FOLDERS = 3
        }
    }
