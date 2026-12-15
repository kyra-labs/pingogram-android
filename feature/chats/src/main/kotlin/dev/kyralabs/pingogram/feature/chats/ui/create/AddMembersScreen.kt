package dev.kyralabs.pingogram.feature.chats.ui.create

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.CreateChatPreviewStates

/**
 * Adding people to a group or channel ([isChannel]) from its info page or members: the member picker titled "Add
 * members" ("Add subscribers"), "Add", and the people Telegram did not add. [onBack] leaves without adding, [onDone]
 * once the people were added.
 */
@Composable
internal fun AddMembersScreen(
    isChannel: Boolean,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddMembersViewModel = hiltViewModel(),
) {
    val state by viewModel.members.collectAsStateWithLifecycle()
    val adding by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CreateChatEffects(viewModel.effects, snackbarHostState, onNext = {}, onOpenChat = { onDone() })
    MemberPickerScreen(
        state = state,
        title = stringResource(if (isChannel) R.string.create_channel_members else R.string.add_members_title),
        action = stringResource(R.string.create_add),
        onEvent = viewModel::onMembersEvent,
        onAction = viewModel::onAdd,
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        isWorking = adding.isAdding,
        floodWait = adding.floodWait,
    )
    adding.notAdded?.let { NotAddedAlert(it, isChannel = isChannel, onEvent = viewModel::onNotAddedEvent) }
}

@PingogramPreviews
@Composable
private fun AddMembersScreenPreview(
    @PreviewParameter(CreateChatPreviewStates.Members::class) state: MemberPickerUiState,
) {
    PingogramPreview {
        MemberPickerScreen(
            state = state,
            title = stringResource(R.string.add_members_title),
            action = stringResource(R.string.create_add),
            onEvent = {},
            onAction = {},
            onBack = {},
        )
    }
}
