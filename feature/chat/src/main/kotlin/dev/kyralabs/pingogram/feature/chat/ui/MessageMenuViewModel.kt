package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Where a message's actions open and which of them the user switched off (Settings → Chats → "Message menu",
 * `REQUIREMENTS.md` FR-C6), for the routes of the conversation and of its pinned messages to hand down through
 * [LocalMessageMenuStyle] and [LocalSwitchedOffActions]; the device's, not the chat's.
 */
@HiltViewModel
class MessageMenuViewModel
    @Inject
    constructor(
        settings: MessageMenuSettingsRepository,
    ) : ViewModel() {
        val style: StateFlow<MessageMenuStyle> = settings.style.whileSubscribed(MessageMenuStyle.NextToMessage)

        val switchedOff: StateFlow<ImmutableSet<MessageMenuItem>> =
            settings.switchedOff.whileSubscribed(persistentSetOf())

        private fun <T> Flow<T>.whileSubscribed(first: T): StateFlow<T> =
            stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), first)

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** Where the actions of the messages below open ([rememberMessageLiftState]); the page's route provides it. */
internal val LocalMessageMenuStyle = staticCompositionLocalOf { MessageMenuStyle.NextToMessage }

/** What the user switched off for the menus of the messages below; the page's route provides it. */
internal val LocalSwitchedOffActions = staticCompositionLocalOf<ImmutableSet<MessageMenuItem>> { persistentSetOf() }
