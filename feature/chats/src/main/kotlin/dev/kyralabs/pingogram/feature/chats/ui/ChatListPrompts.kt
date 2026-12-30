package dev.kyralabs.pingogram.feature.chats.ui

import android.os.Build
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
import dev.kyralabs.pingogram.feature.chats.ui.update.UpdatePromptViewModel

/**
 * The cards above the chat list, at most one at a time: the request to allow notifications, then the offer to restore a
 * backup, which opens through [onOpenBackup], then a newer Pingogram, only where it updates itself
 * ([LocalUpdateLauncher]). Each waits until it is known that none before it shows, so that no card comes only to make
 * way for another. Before Android 13 there is no request to wait for.
 */
@Composable
internal fun ChatListPrompts(
    onOpenBackup: (document: String) -> Unit,
    modifier: Modifier = Modifier,
    notifications: NotificationPromptViewModel = hiltViewModel(),
    restore: RestorePromptViewModel = hiltViewModel(),
    update: UpdatePromptViewModel? = LocalUpdateLauncher.current?.let { hiltViewModel() },
) {
    val notificationState by notifications.uiState.collectAsStateWithLifecycle()
    val restoreState by restore.uiState.collectAsStateWithLifecycle()
    val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val mayAskForNotifications = needsPermission && notificationState != NotificationPromptUiState.Hidden
    val mayOfferRestore = restoreState != RestorePromptUiState.Hidden
    Column(modifier) {
        NotificationPromptHost(viewModel = notifications)
        RestorePromptHost(onOpenBackup = onOpenBackup, isHeldBack = mayAskForNotifications, viewModel = restore)
        val openUpdate = LocalUpdateLauncher.current
        if (openUpdate != null && update != null) {
            UpdatePromptHost(openUpdate, isHeldBack = mayAskForNotifications || mayOfferRestore, viewModel = update)
        }
    }
}
