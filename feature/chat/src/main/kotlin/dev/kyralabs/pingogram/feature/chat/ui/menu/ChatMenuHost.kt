package dev.kyralabs.pingogram.feature.chat.ui.menu

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.component.ConfirmationDialog
import dev.kyralabs.pingogram.core.ui.component.DeleteChatDialog
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.topics.showError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** [viewModel]'s questions and what follows them, as below; nothing without it. */
@Composable
internal fun ChatMenuHost(
    viewModel: ChatMenuViewModel?,
    snackbarHostState: SnackbarHostState,
    onLeft: () -> Unit,
) {
    if (viewModel == null) return
    val menu by viewModel.state.collectAsStateWithLifecycle()
    ChatMenuHost(menu.dialog, viewModel.effects, viewModel::onEvent, snackbarHostState, onLeft)
}

/**
 * The questions of "More options" while [dialog] shows one, and what follows a request ([effects]): leaving or
 * deleting closes the conversation ([onLeft]); a cleared history, and what failed, show in [snackbarHostState].
 */
@Composable
internal fun ChatMenuHost(
    dialog: ChatMenuDialog?,
    effects: Flow<ChatMenuEffect>,
    onEvent: (ChatMenuEvent) -> Unit,
    snackbarHostState: SnackbarHostState,
    onLeft: () -> Unit,
) {
    val resources = LocalResources.current
    val showDetails = isDebuggable()
    val currentOnLeft by rememberUpdatedState(onLeft)
    LaunchedEffect(effects) {
        effects.collect { effect ->
            when (effect) {
                ChatMenuEffect.Left -> {
                    currentOnLeft()
                }

                ChatMenuEffect.HistoryCleared -> {
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.chat_menu_history_cleared)) }
                }

                is ChatMenuEffect.Failed -> {
                    launch {
                        snackbarHostState.showError(errorMessage(resources, effect.error, showDetails), effect.error)
                    }
                }
            }
        }
    }
    when (dialog) {
        null -> {}

        ChatMenuDialog.ClearHistory -> {
            ConfirmationDialog(
                title = stringResource(R.string.chat_menu_clear_history_title),
                text = stringResource(R.string.chat_menu_clear_history_text),
                confirm = stringResource(R.string.chat_menu_clear_history_confirm),
                onConfirm = { onEvent(ChatMenuEvent.ConfirmClearHistory) },
                onDismiss = { onEvent(ChatMenuEvent.DismissDialog) },
            )
        }

        is ChatMenuDialog.Delete -> {
            DeleteChatDialog(
                dialog = dialog.dialog,
                onConfirm = { onEvent(ChatMenuEvent.ConfirmDelete(it)) },
                onDismiss = { onEvent(ChatMenuEvent.DismissDialog) },
            )
        }
    }
}
