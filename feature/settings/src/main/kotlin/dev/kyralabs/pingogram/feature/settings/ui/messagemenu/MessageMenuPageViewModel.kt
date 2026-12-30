package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.ListenSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * What the Message menu page shows.
 *
 * @property style where a message's menu opens; null until the settings are read.
 * @property switchedOff what the menu has under "More".
 * @property listens messages can be listened to, so the menu has "Listen".
 */
@Immutable
data class MessageMenuPageUiState(
    val style: MessageMenuStyle? = null,
    val switchedOff: ImmutableSet<MessageMenuItem> = persistentSetOf(),
    val listens: Boolean = true,
)

/** What the user changes on the Message menu page, handled by [MessageMenuPageViewModel.onEvent]. */
sealed interface MessageMenuPageEvent {
    /** The menu opens as [style] says from now on. */
    data class SetStyle(
        val style: MessageMenuStyle,
    ) : MessageMenuPageEvent

    /** The menu shows [item], or has it under "More", from now on. */
    data class SetShown(
        val item: MessageMenuItem,
        val shown: Boolean,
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
        listen: ListenSettingsRepository,
    ) : ViewModel() {
        val uiState: StateFlow<MessageMenuPageUiState> =
            combine(settings.style, settings.switchedOff, listen.enabled, ::MessageMenuPageUiState)
                .stateIn(viewModelScope, SharingStarted.Eagerly, MessageMenuPageUiState())

        private val effectChannel = Channel<MessageMenuPageEffect>(Channel.BUFFERED)
        val effects: Flow<MessageMenuPageEffect> = effectChannel.receiveAsFlow()

        fun onEvent(event: MessageMenuPageEvent) {
            viewModelScope.launch {
                when (event) {
                    is MessageMenuPageEvent.SetStyle -> settings.setStyle(event.style)
                    is MessageMenuPageEvent.SetShown -> settings.setShown(event.item, event.shown)
                }.onFailure { effectChannel.trySend(MessageMenuPageEffect.ShowError(it)) }
            }
        }
    }
