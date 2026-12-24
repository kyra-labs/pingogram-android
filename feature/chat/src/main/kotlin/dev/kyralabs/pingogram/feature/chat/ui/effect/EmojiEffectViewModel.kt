package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.domain.model.ChatAction
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.repository.ChatActionRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.EmojiEffectRepository
import dev.kyralabs.pingogram.core.domain.repository.TypingStatusRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * What TDLib does for the effects of chat [chatId]'s big emoji (`REQUIREMENTS.md` FR-X32), for the conversation's
 * [EmojiEffects]; apart from `ChatViewModel`, as nothing of it is in the messages.
 */
@HiltViewModel(assistedFactory = EmojiEffectViewModel.Factory::class)
class EmojiEffectViewModel
    @AssistedInject
    constructor(
        @Assisted val chatId: Long,
        private val emojiEffects: EmojiEffectRepository,
        chats: ChatRepository,
        private val chatActions: ChatActionRepository,
        private val typingStatus: TypingStatusRepository,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(chatId: Long): EmojiEffectViewModel
        }

        /** Whether the chat is a private one, the only kind with effects; a secret chat is not. */
        val isPrivate: StateFlow<Boolean> =
            chats
                .chat(chatId)
                .map { it?.type is ChatType.Private }
                .stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = chats.knownChat(chatId)?.type is ChatType.Private,
                )

        /** The other person's taps on big emoji of this chat, as they come. */
        val taps: Flow<EmojiEffectTap> = emojiEffects.taps.filter { it.chatId == chatId }

        /** Tells the other person of a tap on message [messageId]'s emoji: its effect, null for none. */
        suspend fun tap(messageId: Long): Sticker? = emojiEffects.tap(chatId, messageId).getOrNull()

        /** The effect of the other person's tap on [emoji] plays here, which they see unless typing status is off. */
        fun onWatching(emoji: String) {
            viewModelScope.launch {
                if (typingStatus.enabled.first()) {
                    chatActions.send(chatId, topic = null, ChatAction.WatchingAnimations(emoji))
                }
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** The conversation's [EmojiEffectViewModel], which its route provides; null elsewhere: no emoji has effects. */
internal val LocalEmojiEffectViewModel = staticCompositionLocalOf<EmojiEffectViewModel?> { null }
