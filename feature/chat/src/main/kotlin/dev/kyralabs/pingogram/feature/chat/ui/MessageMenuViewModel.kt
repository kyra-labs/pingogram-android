package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Where a message's actions open (Settings → Chats → "Message menu", `REQUIREMENTS.md` FR-C6), for the routes of the
 * conversation and of its pinned messages to hand down through [LocalMessageMenuStyle]; the device's, not the chat's.
 */
@HiltViewModel
class MessageMenuViewModel
    @Inject
    constructor(
        settings: MessageMenuSettingsRepository,
    ) : ViewModel() {
        val style: StateFlow<MessageMenuStyle> =
            settings.style.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                MessageMenuStyle.NextToMessage,
            )

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** Where the actions of the messages below open ([rememberMessageLiftState]); the page's route provides it. */
internal val LocalMessageMenuStyle = staticCompositionLocalOf { MessageMenuStyle.NextToMessage }
