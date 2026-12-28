package dev.kyralabs.pingogram.feature.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import dev.kyralabs.pingogram.core.domain.repository.PrivacyScreenRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Privacy and security's "Privacy screen" (`REQUIREMENTS.md` FR-X25), off by default ([PrivacyScreenRepository]): null
 * until read, then the setting; a change that cannot be saved is an error.
 */
@HiltViewModel
class PrivacyScreenViewModel
    @Inject
    constructor(
        private val repository: PrivacyScreenRepository,
        powerSaving: PowerSavingPolicy,
    ) : ViewModel() {
        val enabled: StateFlow<Boolean?> =
            repository.enabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

        /** Whether the page's samples hold still, as stickers do while power saving turns their animation off. */
        val still: StateFlow<Boolean> =
            powerSaving.inEffect
                .map { it.stillStickers }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), false)

        private val errorChannel = Channel<DomainError>(Channel.BUFFERED)
        val errors: Flow<DomainError> = errorChannel.receiveAsFlow()

        fun onCheckedChange(enabled: Boolean) {
            viewModelScope.launch { repository.setEnabled(enabled).onFailure { errorChannel.trySend(it) } }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }
