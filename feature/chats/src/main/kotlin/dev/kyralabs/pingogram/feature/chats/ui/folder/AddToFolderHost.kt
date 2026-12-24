package dev.kyralabs.pingogram.feature.chats.ui.folder

import android.content.res.Resources
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.ChatSelection
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** What the selection toolbar's "Add to folder" does to the [selection]; null without folders, which hides it. */
@Composable
internal fun addToFolderAction(
    viewModel: AddToFolderViewModel,
    selection: ChatSelection?,
): (() -> Unit)? {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    return if (selection != null && state.hasFolders) {
        { viewModel.onEvent(AddToFolderEvent.Open(selection.chatIds)) }
    } else {
        null
    }
}

/** The sheet while it is open, and its snackbars; a folder tapped there ends selection mode ([onEndSelection]). */
@Composable
internal fun AddToFolderHost(
    viewModel: AddToFolderViewModel,
    snackbarHostState: SnackbarHostState,
    onEndSelection: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    state.choices?.let { choices ->
        AddToFolderSheet(choices) { event ->
            viewModel.onEvent(event)
            if (event is AddToFolderEvent.Choose) onEndSelection()
        }
    }
    AddToFolderEffects(viewModel.effects, snackbarHostState, viewModel::onEvent)
}

/** Says what became of the chats, in place of the snackbar shown; one with "Undo" stays long. */
@Composable
private fun AddToFolderEffects(
    effects: Flow<AddToFolderEffect>,
    snackbarHostState: SnackbarHostState,
    onEvent: (AddToFolderEvent) -> Unit,
) {
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(effects) {
        var snackbar: Job? = null
        effects.collect { effect ->
            val added = effect as? AddToFolderEffect.Added
            val message =
                when (effect) {
                    is AddToFolderEffect.Added -> addedMessage(resources, effect, showErrorDetails)
                    is AddToFolderEffect.ShowError -> errorMessage(resources, effect.error, showErrorDetails)
                }
            if (message.isEmpty()) return@collect
            snackbar?.cancel()
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbar =
                launch {
                    val result =
                        snackbarHostState.showSnackbar(
                            message = message,
                            actionLabel = added?.let { resources.getString(R.string.chat_list_undo) },
                            duration = if (added != null) SnackbarDuration.Long else SnackbarDuration.Short,
                        )
                    if (result == SnackbarResult.ActionPerformed && added != null) {
                        currentOnEvent(AddToFolderEvent.Undo(added.chats))
                    }
                }
        }
    }
}

/** "Chat added to Work", "Added 3 chats to Work", or "Added 2 of 3 chats to Work." and why the rest was not. */
private fun addedMessage(
    resources: Resources,
    effect: AddToFolderEffect.Added,
    showErrorDetails: Boolean,
): String {
    val count = effect.chats.chatIds.size
    val reason = effect.error?.let { errorMessage(resources, it, showErrorDetails) }.orEmpty()
    return when {
        reason.isNotEmpty() -> {
            resources.getQuantityString(
                R.plurals.chat_list_folder_added_some,
                effect.requested,
                count,
                effect.requested,
                effect.title,
                reason,
            )
        }

        count == 1 -> {
            resources.getString(R.string.chat_list_folder_added_one, effect.title)
        }

        else -> {
            resources.getQuantityString(R.plurals.chat_list_folder_added_many, count, count, effect.title)
        }
    }
}
