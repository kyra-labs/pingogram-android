package dev.kyralabs.pingogram.feature.chat.ui.pinned

import android.content.Context
import android.view.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.file.ExternalFileResult
import dev.kyralabs.pingogram.core.ui.file.viewTdlibFile
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.core.ui.trace.MediaViewerTrace
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.content.LocalVideoNoteSurface
import dev.kyralabs.pingogram.feature.chat.ui.copiedNotice
import dev.kyralabs.pingogram.feature.chat.ui.copyPlainText
import dev.kyralabs.pingogram.feature.chat.ui.openedFileNotice
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The pinned messages page of the route's conversation (`docs/DESIGN_SYSTEM.md` §6 "Pinned messages bar"): hoists
 * [PinnedMessagesViewModel], asks before unpinning them all, and turns its effects into snackbars and copies; it goes
 * where [navigation] says: back to the conversation after a jump, which shows the message, the media viewer for a
 * tapped photo, video or GIF, and the profiles and chats messages name. A downloaded document opens in another app
 * through [openFile], or a snackbar says that no app can. What plays pauses when the page stops, and a round video
 * message draws on the page's player.
 */
@Composable
internal fun PinnedMessagesRoute(
    navigation: PinnedPageNavigation,
    modifier: Modifier = Modifier,
    viewModel: PinnedMessagesViewModel = hiltViewModel(),
    openFile: Context.(path: String, mimeType: String?, chooserTitle: String) -> ExternalFileResult =
        Context::viewTdlibFile,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    PinnedEffects(viewModel, snackbarHostState, navigation, openFile)
    // What plays pauses while another screen covers the page or the app is in the background.
    LifecycleStartEffect(viewModel) { onStopOrDispose { viewModel.onEvent(PinnedPageEvent.Stopped) } }
    val videoNoteSurface = remember(viewModel) { { surface: Surface? -> viewModel.videoNoteSurface = surface } }
    CompositionLocalProvider(LocalVideoNoteSurface provides videoNoteSurface) {
        PinnedMessagesScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onBack = navigation.onBack,
            modifier = modifier,
            transfers = viewModel.transfers,
            snackbarHostState = snackbarHostState,
        )
    }
    if (state.confirmUnpinAll) {
        UnpinAllAlert(
            onConfirm = { viewModel.onEvent(PinnedPageEvent.ConfirmUnpinAll) },
            onDismiss = { viewModel.onEvent(PinnedPageEvent.DismissUnpinAll) },
        )
    }
}

/**
 * Turns [viewModel]'s effects into what the page does: going where [navigation] says, another app through [openFile],
 * the clipboard, and snackbars on [snackbarHostState], the newest replacing the one shown.
 */
@Composable
private fun PinnedEffects(
    viewModel: PinnedMessagesViewModel,
    snackbarHostState: SnackbarHostState,
    navigation: PinnedPageNavigation,
    openFile: Context.(path: String, mimeType: String?, chooserTitle: String) -> ExternalFileResult,
) {
    val currentNavigation by rememberUpdatedState(navigation)
    val context = LocalContext.current
    val resources = LocalResources.current
    val showDetails = isDebuggable()
    LaunchedEffect(viewModel) {
        var snackbar: Job? = null
        viewModel.effects.collect { effect ->
            val message =
                when (effect) {
                    PinnedPageEffect.Leave -> {
                        currentNavigation.onBack()
                        ""
                    }

                    is PinnedPageEffect.OpenMedia -> {
                        // The viewer ends the section once it has drawn the media's page (docs/PERFORMANCE.md §9).
                        MediaViewerTrace.beginOpen()
                        currentNavigation.onOpenMedia(effect.chatId, effect.messageId)
                        ""
                    }

                    is PinnedPageEffect.OpenProfile -> {
                        currentNavigation.onOpenProfile(effect.userId)
                        ""
                    }

                    is PinnedPageEffect.OpenChat -> {
                        currentNavigation.onOpenChat(effect.chatId)
                        ""
                    }

                    is PinnedPageEffect.OpenMessage -> {
                        currentNavigation.onOpenMessage(effect.chatId, effect.messageId)
                        ""
                    }

                    PinnedPageEffect.ForwardSourceHidden -> {
                        resources.getString(R.string.chat_forward_source_hidden)
                    }

                    is PinnedPageEffect.OpenFile -> {
                        context.openedFileNotice(effect.open, resources, openFile)
                    }

                    is PinnedPageEffect.CopyText -> {
                        context.copyPlainText(effect.text)
                        copiedNotice(resources)
                    }

                    PinnedPageEffect.PlaybackFailed -> {
                        resources.getString(R.string.content_playback_failed)
                    }

                    PinnedPageEffect.UnpinnedAll -> {
                        resources.getString(R.string.pinned_unpinned_all)
                    }

                    is PinnedPageEffect.ShowError -> {
                        errorMessage(resources, effect.error, showDetails)
                    }
                }
            if (message.isNotEmpty()) {
                snackbar?.cancel()
                snackbar = launch { snackbarHostState.showSnackbar(message) }
            }
        }
    }
}

/** The destructive question before every message of the conversation is unpinned for everyone. */
@Composable
private fun UnpinAllAlert(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(UiR.drawable.ic_keep_off), contentDescription = null) },
        title = { Text(stringResource(R.string.pinned_unpin_all_title)) },
        text = { Text(stringResource(R.string.pinned_unpin_all_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.pinned_unpin_all_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.pinned_unpin_all_cancel))
            }
        },
    )
}
