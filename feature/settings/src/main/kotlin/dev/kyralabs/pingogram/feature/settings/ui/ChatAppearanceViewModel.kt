package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.BubbleCorners
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.domain.repository.AppearanceRepository
import dev.kyralabs.pingogram.core.domain.repository.WallpaperRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Chat appearance page shows: nothing until the settings are read, then the settings. */
@Immutable
sealed interface ChatAppearanceUiState {
    data object Loading : ChatAppearanceUiState

    /** The saved [appearance] and the account's wallpapers ([account]), for the preview and the "Wallpaper" row. */
    data class Content(
        val appearance: ChatAppearance,
        val account: AccountWallpapers = AccountWallpapers(),
    ) : ChatAppearanceUiState
}

/** What the user changes on the Chat appearance page, handled by [ChatAppearanceViewModel.onEvent]. */
sealed interface ChatAppearanceEvent {
    /** Message text's [scale], saved on its nearest step. */
    data class SetTextScale(
        val scale: Float,
    ) : ChatAppearanceEvent

    data class SetBubbleCorners(
        val corners: BubbleCorners,
    ) : ChatAppearanceEvent

    /** How much the conversation's top bar shows (`docs/DESIGN_SYSTEM.md` §13.5). */
    data class SetChatHeaderStyle(
        val style: ChatHeaderStyle,
    ) : ChatAppearanceEvent

    /** How group bubbles are colored (`docs/DESIGN_SYSTEM.md` §13.6). */
    data class SetGroupBubbles(
        val bubbles: GroupBubbles,
    ) : ChatAppearanceEvent

    /** "Shouts" turned on or off (`docs/DESIGN_SYSTEM.md` §13.6). */
    data class SetShouts(
        val show: Boolean,
    ) : ChatAppearanceEvent
}

/** One-off side effects of [ChatAppearanceViewModel], handled once by its route. */
sealed interface ChatAppearanceEffect {
    /** A setting could not be saved, shown in a snackbar (errors are never dialogs). */
    data class ShowError(
        val error: DomainError,
    ) : ChatAppearanceEffect
}

/**
 * The Chat appearance page (`REQUIREMENTS.md` FR-S1): the saved [ChatAppearance], and saving what the user picks. The
 * page shows what is saved, which the theme ([dev.kyralabs.pingogram.core.ui.theme.ChatStyle]) and so the page's own
 * preview follow too: a change shows at once, and one that cannot be saved shows nowhere.
 *
 * The wallpaper is set on its own page (ADR 0041, `WallpaperPageViewModel`); this page shows the account's in its
 * preview and summary.
 */
@HiltViewModel
class ChatAppearanceViewModel
    @Inject
    constructor(
        private val appearanceRepository: AppearanceRepository,
        wallpaperRepository: WallpaperRepository,
    ) : ViewModel() {
        private val effectChannel = Channel<ChatAppearanceEffect>(Channel.BUFFERED)
        val effects: Flow<ChatAppearanceEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<ChatAppearanceUiState> =
            combine(appearanceRepository.appearance, wallpaperRepository.defaults) { settings, account ->
                ChatAppearanceUiState.Content(settings.chat, account)
            }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatAppearanceUiState.Loading)

        fun onEvent(event: ChatAppearanceEvent) {
            viewModelScope.launch {
                save(event).onFailure { effectChannel.trySend(ChatAppearanceEffect.ShowError(it)) }
            }
        }

        private suspend fun save(event: ChatAppearanceEvent): Outcome<Unit> =
            with(appearanceRepository) {
                when (event) {
                    is ChatAppearanceEvent.SetTextScale -> setChatTextScale(ChatAppearance.textScaleOf(event.scale))
                    is ChatAppearanceEvent.SetBubbleCorners -> setBubbleCorners(event.corners)
                    is ChatAppearanceEvent.SetChatHeaderStyle -> setChatHeaderStyle(event.style)
                    is ChatAppearanceEvent.SetGroupBubbles -> setGroupBubbles(event.bubbles)
                    is ChatAppearanceEvent.SetShouts -> setShouts(event.show)
                }
            }
    }
