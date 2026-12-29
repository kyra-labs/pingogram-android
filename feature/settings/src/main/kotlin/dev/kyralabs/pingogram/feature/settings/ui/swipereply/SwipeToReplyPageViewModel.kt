package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Swipe to reply page shows: which way a message is swiped to reply, null until that is read. */
@Immutable
data class SwipeToReplyPageUiState(
    val direction: SwipeToReplyDirection? = null,
)

/** What the user changes on the Swipe to reply page, handled by [SwipeToReplyPageViewModel.onEvent]. */
sealed interface SwipeToReplyPageEvent {
    /** Messages are swiped to reply as [direction] says from now on. */
    data class SetDirection(
        val direction: SwipeToReplyDirection,
    ) : SwipeToReplyPageEvent
}

/** One-off side effects of [SwipeToReplyPageViewModel], handled once by its route. */
sealed interface SwipeToReplyPageEffect {
    /** A choice could not be saved, shown in a snackbar. */
    data class ShowError(
        val error: DomainError,
    ) : SwipeToReplyPageEffect
}

/** The Swipe to reply page (`REQUIREMENTS.md` FR-X33): shows what is saved, so not a choice that could not be. */
@HiltViewModel
class SwipeToReplyPageViewModel
    @Inject
    constructor(
        private val settings: SwipeToReplySettingsRepository,
    ) : ViewModel() {
        val uiState: StateFlow<SwipeToReplyPageUiState> =
            settings.direction
                .map(::SwipeToReplyPageUiState)
                .stateIn(viewModelScope, SharingStarted.Eagerly, SwipeToReplyPageUiState())

        private val effectChannel = Channel<SwipeToReplyPageEffect>(Channel.BUFFERED)
        val effects: Flow<SwipeToReplyPageEffect> = effectChannel.receiveAsFlow()

        fun onEvent(event: SwipeToReplyPageEvent) {
            viewModelScope.launch {
                when (event) {
                    is SwipeToReplyPageEvent.SetDirection -> settings.setDirection(event.direction)
                }.onFailure { effectChannel.trySend(SwipeToReplyPageEffect.ShowError(it)) }
            }
        }
    }
