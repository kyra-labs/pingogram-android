package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.component.LocalUpdateLauncher
import dev.kyralabs.pingogram.feature.chats.ui.restore.RestorePromptHost
import dev.kyralabs.pingogram.feature.chats.ui.restore.RestorePromptUiState
import dev.kyralabs.pingogram.feature.chats.ui.restore.RestorePromptViewModel
import dev.kyralabs.pingogram.feature.chats.ui.update.UpdatePromptHost

/**
 * The cards above the chat list, at most one at a time: the request to allow notifications, then the offer to restore a
 * backup, which opens through [onOpenBackup], then a newer Pingogram, only where it updates itself
 * ([LocalUpdateLauncher]).
 */
@Composable
internal fun ChatListPrompts(
    onOpenBackup: (document: String) -> Unit,
    modifier: Modifier = Modifier,
    notifications: NotificationPromptViewModel = hiltViewModel(),
    restore: RestorePromptViewModel = hiltViewModel(),
) {
    val notificationState by notifications.uiState.collectAsStateWithLifecycle()
    val restoreState by restore.uiState.collectAsStateWithLifecycle()
    val asksForNotifications = notificationState != NotificationPromptUiState.Hidden
    val offersRestore = restoreState != RestorePromptUiState.Hidden
    Column(modifier) {
        NotificationPromptHost(viewModel = notifications)
        RestorePromptHost(onOpenBackup = onOpenBackup, isHeldBack = asksForNotifications, viewModel = restore)
        LocalUpdateLauncher.current?.let { openUpdate ->
            UpdatePromptHost(onOpenUpdate = openUpdate, isHeldBack = asksForNotifications || offersRestore)
        }
    }
}
