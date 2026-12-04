package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatAbilities
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.DeleteChatAction
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/**
 * The end of the conversation's "More options" for chat [chatId] (`docs/DESIGN_SYSTEM.md` §13.5, "Top bar actions"):
 * "Report", "Clear history", and "Leave group", "Leave channel" or "Delete chat", each only where TDLib allows it
 * ([state]). TDLib reports no change of what a chat allows, so it is read again whenever the chat's type changes or
 * it joins or leaves the chat lists; while unread, or where reading it failed, none shows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ChatMenuViewModel.Factory::class)
class ChatMenuViewModel
    @AssistedInject
    constructor(
        @Assisted private val chatId: Long,
        private val chats: ChatRepository,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(chatId: Long): ChatMenuViewModel
        }

        /** What the chat allows; null until TDLib said, or where it could not. */
        private val items: Flow<MenuItems?> =
            chats
                .chat(chatId)
                .map { chat -> chat?.let { it.type to it.positions.isNotEmpty() } }
                .distinctUntilChanged()
                .mapLatest { read ->
                    val type = read?.first ?: return@mapLatest null
                    (chats.abilities(chatId) as? Outcome.Success)?.value?.let { menuItems(type, it) }
                }

        val state: StateFlow<ChatMenuUiState> =
            items
                .map { items ->
                    ChatMenuUiState(
                        canReport = items?.canReport == true,
                        canClearHistory = items?.canClearHistory == true,
                        deleteKind = items?.deleteKind,
                    )
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ChatMenuUiState())

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** What "More options" offers at its end, from what chat of [type] allows ([abilities]). */
internal fun menuItems(
    type: ChatType,
    abilities: ChatAbilities,
): MenuItems {
    val isChannel = type is ChatType.Supergroup && type.isChannel
    val deleteKind =
        when {
            abilities.delete.action == DeleteChatAction.Leave -> {
                if (isChannel) DeleteKind.LeaveChannel else DeleteKind.LeaveGroup
            }

            // A group or channel the user is not in, opened by its link: in no list, nothing to delete.
            type is ChatType.Supergroup && !abilities.delete.canDeleteForEveryone && !abilities.canClearHistory -> {
                null
            }

            else -> {
                DeleteKind.DeleteChat
            }
        }
    return MenuItems(abilities.canBeReported, abilities.canClearHistory, deleteKind)
}

/** "Report", "Clear history", and what deleting the chat does ([deleteKind]; null offers no deleting). */
internal data class MenuItems(
    val canReport: Boolean,
    val canClearHistory: Boolean,
    val deleteKind: DeleteKind?,
)
