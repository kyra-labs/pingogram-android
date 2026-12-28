package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Message menu page shows: where a message's menu opens, null until that is read. */
@Immutable
data class MessageMenuPageUiState(
    val style: MessageMenuStyle? = null,
)

/** What the user changes on the Message menu page, handled by [MessageMenuPageViewModel.onEvent]. */
sealed interface MessageMenuPageEvent {
    /** The menu opens as [style] says from now on. */
    data class SetStyle(
        val style: MessageMenuStyle,
    ) : MessageMenuPageEvent
}

/** One-off side effects of [MessageMenuPageViewModel], handled once by its route. */
sealed interface MessageMenuPageEffect {
    /** A choice could not be saved, shown in a snackbar. */
    data class ShowError(
        val error: DomainError,
    ) : MessageMenuPageEffect
}

/** The Message menu page (`REQUIREMENTS.md` FR-C6): shows what is saved, so a choice that wasn't saved doesn't show. */
@HiltViewModel
class MessageMenuPageViewModel
    @Inject
    constructor(
        private val settings: MessageMenuSettingsRepository,
    ) : ViewModel() {
        val uiState: StateFlow<MessageMenuPageUiState> =
            settings.style
                .map(::MessageMenuPageUiState)
                .stateIn(viewModelScope, SharingStarted.Eagerly, MessageMenuPageUiState())

        private val effectChannel = Channel<MessageMenuPageEffect>(Channel.BUFFERED)
        val effects: Flow<MessageMenuPageEffect> = effectChannel.receiveAsFlow()

        fun onEvent(event: MessageMenuPageEvent) {
            viewModelScope.launch {
                when (event) {
                    is MessageMenuPageEvent.SetStyle -> settings.setStyle(event.style)
                }.onFailure { effectChannel.trySend(MessageMenuPageEffect.ShowError(it)) }
            }
        }
    }
