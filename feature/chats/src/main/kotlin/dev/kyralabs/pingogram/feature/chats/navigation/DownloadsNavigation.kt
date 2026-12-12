package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.kyralabs.pingogram.feature.chats.ui.downloads.DownloadsRoute
import dev.kyralabs.pingogram.core.navigation.DownloadsRoute as DownloadsDestination

/**
 * Adds Downloads (`REQUIREMENTS.md` "Downloads"), [DownloadsDestination], to the graph; [onBack] leaves it, a file
 * shows its message through [onOpenMessage], and "Automatic download" opens Data and storage through
 * [onOpenAutomaticDownload].
 */
fun NavGraphBuilder.downloadsScreen(
    onBack: () -> Unit,
    onOpenMessage: (chatId: Long, messageId: Long) -> Unit,
    onOpenAutomaticDownload: () -> Unit,
) {
    composable<DownloadsDestination> {
        DownloadsRoute(
            onBack = onBack,
            onOpenMessage = onOpenMessage,
            onOpenAutomaticDownload = onOpenAutomaticDownload,
        )
    }
}

/** Pushes Downloads above what shows, once. */
fun NavController.navigateToDownloads() {
    navigate(DownloadsDestination) { launchSingleTop = true }
}
