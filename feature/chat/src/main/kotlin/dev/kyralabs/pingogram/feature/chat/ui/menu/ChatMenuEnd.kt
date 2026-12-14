package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.component.DeleteKind
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.BarAction
import dev.kyralabs.pingogram.core.ui.R as UiR

/** The items at the end of the conversation's "More options" (`docs/DESIGN_SYSTEM.md` §13.5); none where unprovided. */
internal val LocalChatMenuEnd = compositionLocalOf<List<BarAction>> { emptyList() }

/**
 * The end of "More options" of [viewModel]'s chat ([rememberChatMenuEnd]), with the dialogs and snackbars its items
 * lead to ([ChatMenuHost], in [snackbarHostState]); [onLeft] once the user has left or deleted the chat. Nothing
 * without [viewModel].
 */
@Composable
internal fun rememberChatMenu(
    viewModel: ChatMenuViewModel?,
    title: UiText?,
    snackbarHostState: SnackbarHostState,
    onLeft: () -> Unit,
    onReport: () -> Unit,
): List<BarAction> {
    if (viewModel == null) return emptyList()
    val menu by viewModel.state.collectAsStateWithLifecycle()
    val onMenuEvent = remember(viewModel) { viewModel::onEvent }
    ChatMenuHost(menu.dialog, viewModel.effects, onMenuEvent, snackbarHostState, onLeft)
    return rememberChatMenuEnd(menu, title, onMenuEvent, onReport)
}

/**
 * The end of "More options" for [state]: "Report" ([onReport], the conversation's own report flow), "Clear history",
 * and "Leave group", "Leave channel" or "Delete chat" for the chat whose header shows [title], each where it allows.
 */
@Composable
internal fun rememberChatMenuEnd(
    state: ChatMenuUiState,
    title: UiText?,
    onEvent: (ChatMenuEvent) -> Unit,
    onReport: () -> Unit,
): List<BarAction> {
    val currentOnReport by rememberUpdatedState(onReport)
    return remember(state.canReport, state.canClearHistory, state.deleteKind, title, onEvent) {
        val clear = { onEvent(ChatMenuEvent.ClearHistory) }
        listOfNotNull(
            BarAction(R.string.action_bar_report, UiR.drawable.ic_flag, onClick = { currentOnReport() })
                .takeIf { state.canReport },
            BarAction(R.string.chat_menu_clear_history, UiR.drawable.ic_delete_sweep, onClick = clear)
                .takeIf { state.canClearHistory },
            title?.let { shown ->
                state.deleteKind?.let { kind ->
                    BarAction(kind.label, kind.icon, onClick = { onEvent(ChatMenuEvent.Delete(shown)) })
                }
            },
        )
    }
}

private val DeleteKind.label: Int
    get() =
        when (this) {
            DeleteKind.LeaveGroup -> R.string.chat_menu_leave_group
            DeleteKind.LeaveChannel -> R.string.chat_menu_leave_channel
            DeleteKind.DeleteChat -> R.string.chat_menu_delete
        }

private val DeleteKind.icon: Int
    get() = if (this == DeleteKind.DeleteChat) UiR.drawable.ic_delete else UiR.drawable.ic_logout
