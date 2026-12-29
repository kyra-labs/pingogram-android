package dev.kyralabs.pingogram.feature.chats.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What happens to the card, handled by [UpdatePromptViewModel.onEvent]. */
sealed interface UpdatePromptEvent {
    /** The chat list shows, from the app's start on or again: the moment of the daily check. */
    data object ListShown : UpdatePromptEvent

    /** "Not now": nothing of this version for a week. */
    data object NotNow : UpdatePromptEvent
}

/**
 * The card above the chat list that tells of a newer Pingogram (`docs/adr/0056-in-app-updater.md`), and the daily check
 * that finds it: there is no worker and no alarm, only this list showing. When it is due is [AppUpdateRepository]'s.
 */
@HiltViewModel
class UpdatePromptViewModel
    @Inject
    constructor(
        private val updates: AppUpdateRepository,
    ) : ViewModel() {
        /** The version to tell of, e.g. "2.10.0"; null while there is none. */
        val versionName: StateFlow<String?> =
            combine(updates.isActive, updates.status) { isActive, status ->
                status.update?.versionName?.takeIf { isActive && status.showsCard }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

        fun onEvent(event: UpdatePromptEvent) {
            viewModelScope.launch {
                when (event) {
                    UpdatePromptEvent.ListShown -> updates.checkIfDue()
                    UpdatePromptEvent.NotNow -> updates.hideCard()
                }
            }
        }

        private companion object {
            /** Keeps the state through a rotation, as every screen's view model does. */
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }
