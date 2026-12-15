package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.component.DeleteDialog
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import dev.kyralabs.pingogram.core.ui.text.UiText

/**
 * The end of "More options": "Report" ([canReport]), "Clear history" ([canClearHistory]), and "Leave group", "Leave
 * channel" or "Delete chat" ([deleteKind]; none where null), and the question asked before one of them ([dialog]).
 */
@Immutable
data class ChatMenuUiState(
    val canReport: Boolean = false,
    val canClearHistory: Boolean = false,
    val deleteKind: DeleteKind? = null,
    val dialog: ChatMenuDialog? = null,
)

/** The question before clearing the history, or before leaving or deleting the chat ([DeleteDialog]). */
@Immutable
sealed interface ChatMenuDialog {
    data object ClearHistory : ChatMenuDialog

    data class Delete(
        val dialog: DeleteDialog.Single,
    ) : ChatMenuDialog
}

sealed interface ChatMenuEvent {
    data object ClearHistory : ChatMenuEvent

    /** Leave or delete the chat, whose header shows [title]. */
    data class Delete(
        val title: UiText,
    ) : ChatMenuEvent

    data object ConfirmClearHistory : ChatMenuEvent

    data class ConfirmDelete(
        val forEveryone: Boolean,
    ) : ChatMenuEvent

    data object DismissDialog : ChatMenuEvent
}

/** What the conversation does after a request of "More options". */
sealed interface ChatMenuEffect {
    /** The chat was left or deleted: the conversation closes. */
    data object Left : ChatMenuEffect

    data object HistoryCleared : ChatMenuEffect

    data class Failed(
        val error: DomainError,
    ) : ChatMenuEffect
}
