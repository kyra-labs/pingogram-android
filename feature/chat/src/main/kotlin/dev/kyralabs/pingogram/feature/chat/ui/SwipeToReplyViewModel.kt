package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Which way messages are swiped to reply (Settings → Chats → "Swipe to reply", `REQUIREMENTS.md` FR-X33), for the
 * conversation's route to hand down through [LocalSwipeToReplyDirection]; the device's, not the chat's.
 */
@HiltViewModel
class SwipeToReplyViewModel
    @Inject
    constructor(
        settings: SwipeToReplySettingsRepository,
    ) : ViewModel() {
        val direction: StateFlow<SwipeToReplyDirection> =
            settings.direction.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                SwipeToReplyDirection.TowardEnd,
            )

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** Which way the messages below are swiped to reply ([rememberSwipeReplyStyle]); the conversation's route provides it. */
internal val LocalSwipeToReplyDirection = staticCompositionLocalOf { SwipeToReplyDirection.TowardEnd }
