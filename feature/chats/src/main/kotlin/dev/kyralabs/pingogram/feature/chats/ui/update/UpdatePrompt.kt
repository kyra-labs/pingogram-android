package dev.kyralabs.pingogram.feature.chats.ui.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.PromptAction
import dev.kyralabs.pingogram.feature.chats.ui.PromptCard
import dev.kyralabs.pingogram.feature.chats.ui.PromptVisibility
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The card that tells of a newer Pingogram ([UpdatePromptViewModel]) and opens the Update page through [onOpenUpdate].
 * It waits while another card shows or may still come ([isHeldBack]). Whenever the list shows, it lets the daily check
 * run.
 */
@Composable
internal fun UpdatePromptHost(
    onOpenUpdate: () -> Unit,
    isHeldBack: Boolean,
    modifier: Modifier = Modifier,
    viewModel: UpdatePromptViewModel = hiltViewModel(),
) {
    val versionName by viewModel.versionName.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(UpdatePromptEvent.ListShown) }
    // The version as last shown, kept while the card shrinks away.
    var shown by remember { mutableStateOf(versionName) }
    if (versionName != null) shown = versionName
    PromptVisibility(visible = versionName != null && !isHeldBack, modifier = modifier) {
        UpdatePromptCard(
            versionName = shown.orEmpty(),
            onNotNow = { viewModel.onEvent(UpdatePromptEvent.NotNow) },
            onOpen = onOpenUpdate,
        )
    }
}

/** "Pingogram 2.10.0 is out" with "Not now" and "See what's new". */
@Composable
internal fun UpdatePromptCard(
    versionName: String,
    onNotNow: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) = PromptCard(
    icon = UiR.drawable.ic_download,
    title = stringResource(R.string.update_prompt_title, versionName),
    body = stringResource(R.string.update_prompt_body),
    notNow = PromptAction(stringResource(R.string.update_prompt_not_now), onNotNow),
    action = PromptAction(stringResource(R.string.update_prompt_open), onOpen),
    modifier = modifier,
)

@PingogramPreviews
@Composable
private fun UpdatePromptPreview() {
    PingogramPreview { UpdatePromptCard("2.10.0", onNotNow = {}, onOpen = {}) }
}
