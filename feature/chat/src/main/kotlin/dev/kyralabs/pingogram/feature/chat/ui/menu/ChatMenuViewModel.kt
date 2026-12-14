package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.domain.model.ChatAbilities
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.DeleteChatAction
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupAdministrationRepository
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import dev.kyralabs.pingogram.core.ui.component.deleteDialog
import dev.kyralabs.pingogram.core.ui.text.UiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The end of the conversation's "More options" for chat [chatId] (`docs/DESIGN_SYSTEM.md` §13.5, "Top bar actions"):
 * "Report", "Clear history", and "Leave group", "Leave channel" or "Delete chat", each only where TDLib allows it
 * ([state]). TDLib reports no change of what a chat allows, so it is read again whenever the chat's type changes or
 * it joins or leaves the chat lists; while unread, or where reading it failed, none shows. Clearing, leaving and
 * deleting ask first ([ChatMenuUiState.dialog]); leaving or deleting then closes the conversation, and what fails
 * reaches its snackbar ([effects]). One request at a time: a tap while one runs does nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ChatMenuViewModel.Factory::class)
class ChatMenuViewModel
    @AssistedInject
    constructor(
        @Assisted private val chatId: Long,
        private val chats: ChatRepository,
        private val groups: GroupAdministrationRepository,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(chatId: Long): ChatMenuViewModel
        }

        private val dialog = MutableStateFlow<ChatMenuDialog?>(null)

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
            combine(items, dialog) { items, dialog ->
                ChatMenuUiState(
                    canReport = items?.canReport == true,
                    canClearHistory = items?.canClearHistory == true,
                    deleteKind = items?.deleteKind,
                    dialog = dialog,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ChatMenuUiState())

        private val effectChannel = Channel<ChatMenuEffect>(Channel.BUFFERED)

        /** What the conversation does after a request: close, or say what happened in its snackbar. */
        val effects: Flow<ChatMenuEffect> = effectChannel.receiveAsFlow()

        private var request: Job? = null

        fun onEvent(event: ChatMenuEvent) {
            when (event) {
                ChatMenuEvent.ClearHistory -> if (request?.isActive != true) dialog.value = ChatMenuDialog.ClearHistory
                is ChatMenuEvent.Delete -> requestDelete(event.title)
                ChatMenuEvent.ConfirmClearHistory -> confirmClearHistory()
                is ChatMenuEvent.ConfirmDelete -> confirmDelete(event.forEveryone)
                ChatMenuEvent.DismissDialog -> dialog.value = null
            }
        }

        /**
         * Shows the question before leaving or deleting, once TDLib said what that does and allows now; a snackbar
         * instead where it could not.
         */
        private fun requestDelete(title: UiText) =
            launchRequest {
                val shown =
                    when (val chat = chats.getChat(chatId)) {
                        is Outcome.Failure -> chat
                        is Outcome.Success -> chats.deleteOptions(chatId).map { deleteDialog(chat.value, title, it) }
                    }
                when (shown) {
                    is Outcome.Success -> dialog.value = ChatMenuDialog.Delete(shown.value)
                    is Outcome.Failure -> effectChannel.trySend(ChatMenuEffect.Failed(shown.error))
                }
            }

        private fun confirmClearHistory() {
            if (dialog.value != ChatMenuDialog.ClearHistory) return
            dialog.value = null
            launchRequest { report(groups.clearHistory(chatId), ChatMenuEffect.HistoryCleared) }
        }

        /** Leaves or deletes the chat; for everyone too where [forEveryone] and the dialog offered it. */
        private fun confirmDelete(forEveryone: Boolean) {
            val shown = (dialog.value as? ChatMenuDialog.Delete)?.dialog ?: return
            dialog.value = null
            val everyone = forEveryone && shown.forEveryone != null
            launchRequest { report(chats.deleteChat(chatId, everyone), ChatMenuEffect.Left) }
        }

        private fun launchRequest(block: suspend () -> Unit) {
            if (request?.isActive == true) return
            request = viewModelScope.launch { block() }
        }

        private fun report(
            result: Outcome<Unit>,
            done: ChatMenuEffect,
        ) {
            when (result) {
                is Outcome.Success -> effectChannel.trySend(done)
                is Outcome.Failure -> effectChannel.trySend(ChatMenuEffect.Failed(result.error))
            }
        }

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
