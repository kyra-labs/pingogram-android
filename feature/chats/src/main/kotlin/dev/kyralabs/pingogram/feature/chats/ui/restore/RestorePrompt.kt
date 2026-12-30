package dev.kyralabs.pingogram.feature.chats.ui.restore

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.PromptAction
import dev.kyralabs.pingogram.feature.chats.ui.PromptCard
import dev.kyralabs.pingogram.feature.chats.ui.PromptVisibility
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The restore card above the chat list ([RestorePromptViewModel], `docs/DESIGN_SYSTEM.md` §6 "Backup & restore"): it
 * opens Android's file picker for "Choose file" (`ACTION_OPEN_DOCUMENT`), and Backup & restore with the backup through
 * [onOpenBackup]. It waits while another card shows or may still come ([isHeldBack]).
 */
@Composable
internal fun RestorePromptHost(
    onOpenBackup: (document: String) -> Unit,
    isHeldBack: Boolean,
    modifier: Modifier = Modifier,
    viewModel: RestorePromptViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnOpenBackup by rememberUpdatedState(onOpenBackup)
    val pickFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            uri?.let { viewModel.onEvent(RestorePromptEvent.FilePicked(it.toString())) }
        }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                RestorePromptEffect.PickFile -> pickFile.launch(arrayOf("*/*"))
                is RestorePromptEffect.OpenBackup -> currentOnOpenBackup(effect.document)
            }
        }
    }
    // The card as last shown, kept while it shrinks away, so it does not change as it goes.
    var shown by remember { mutableStateOf(state) }
    if (state.isOffer) shown = state
    PromptVisibility(visible = state.isOffer && !isHeldBack, modifier = modifier) {
        if (shown.isOffer) RestorePromptCard(shown, viewModel::onEvent)
    }
}

private val RestorePromptUiState.isOffer: Boolean
    get() = this is RestorePromptUiState.FromFolder || this == RestorePromptUiState.FromFile

/**
 * "Restore from your backup of 12 Nov?" with "Not now" and "Restore", or "Restore settings from a backup?" with "Not
 * now" and "Choose file".
 */
@Composable
internal fun RestorePromptCard(
    state: RestorePromptUiState,
    onEvent: (RestorePromptEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fromFolder = state is RestorePromptUiState.FromFolder
    val action = if (fromFolder) R.string.restore_prompt_restore else R.string.restore_prompt_choose
    val event = if (fromFolder) RestorePromptEvent.Restore else RestorePromptEvent.ChooseFile
    PromptCard(
        icon = UiR.drawable.ic_history,
        title = title(state),
        body = stringResource(R.string.restore_prompt_body),
        notNow = PromptAction(stringResource(R.string.restore_prompt_not_now)) { onEvent(RestorePromptEvent.NotNow) },
        action = PromptAction(stringResource(action)) { onEvent(event) },
        modifier = modifier,
    )
}

/** "Restore from your backup of 12 Nov?" (day and month in the user's order) or "Restore settings from a backup?". */
@Composable
private fun title(state: RestorePromptUiState): String {
    if (state !is RestorePromptUiState.FromFolder) return stringResource(R.string.restore_prompt_title_file)
    val locale = LocalConfiguration.current.locales[0]
    val date =
        DateTimeFormatter
            .ofPattern(
                android.text.format.DateFormat
                    .getBestDateTimePattern(locale, "d MMM"),
                locale,
            ).format(state.modifiedAt.atZone(ZoneId.systemDefault()))
    return stringResource(R.string.restore_prompt_title_folder, date)
}

@PingogramPreviews
@Composable
private fun RestoreFromFolderPreview() {
    PingogramPreview {
        RestorePromptCard(
            RestorePromptUiState.FromFolder("content://tree/1", Instant.parse("2026-11-12T09:00:00Z")),
            {},
        )
    }
}

@PingogramPreviews
@Composable
private fun RestoreFromFilePreview() {
    PingogramPreview { RestorePromptCard(RestorePromptUiState.FromFile, {}) }
}
