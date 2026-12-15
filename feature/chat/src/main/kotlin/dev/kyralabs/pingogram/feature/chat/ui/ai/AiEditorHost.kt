package dev.kyralabs.pingogram.feature.chat.ui.ai

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.RequestWhen
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.rememberOnDemand
import dev.kyralabs.pingogram.feature.chat.ui.viewModelOrNull

/**
 * Hosts the AI editor of the conversation's composer ([AiEditorViewModel]) of chat [chatId]: offers it to the
 * composer's formatting menu ([LocalAiEditor]) where Telegram's AI may be used, shows its sheet, and puts a result the
 * user chose into [composerText] with "Undo" in [snackbarHostState], which brings the text back as it was; around
 * [content]. The editor works on the composer's text, so its view model is made once there is some, not in the
 * conversation's first frame; after process death with it asked for, at once.
 */
@Composable
internal fun AiEditorHost(
    chatId: Long,
    composerText: ComposerText,
    snackbarHostState: SnackbarHostState,
    content: @Composable () -> Unit,
) {
    val onDemand = rememberOnDemand<Nothing>()
    onDemand.RequestWhen { composerText.content.text.isNotEmpty() }
    val viewModel = onDemand.viewModelOrNull(create = { aiEditor(chatId) }, deliver = { _, _ -> })
    val open = viewModel?.let { rememberAiEditorOpener(it, composerText, snackbarHostState) }
    // One call site, with or without the view model, so the conversation under it stays as it is when it comes.
    CompositionLocalProvider(LocalAiEditor provides open, content = content)
    if (viewModel != null) {
        val sheet by viewModel.sheet.collectAsStateWithLifecycle()
        sheet?.let { AiEditorSheet(it, viewModel::onEvent) }
    }
}

/** Where the composer opens the editor of [viewModel] on a text; null where Telegram's AI may not be used. */
@Composable
private fun rememberAiEditorOpener(
    viewModel: AiEditorViewModel,
    composerText: ComposerText,
    snackbarHostState: SnackbarHostState,
): ((FormattedText) -> Unit)? {
    val available by viewModel.isAvailable.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    LaunchedEffect(viewModel, composerText) {
        // After process death the editor opens again on the composer's text, which only the route holds.
        if (viewModel.needsText) viewModel.onEvent(AiEditorEvent.Open(composerText.content))
    }
    LaunchedEffect(viewModel, composerText) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AiEditorEffect.Use -> {
                    composerText.setContent(effect.text)
                    val result =
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.ai_editor_used),
                            actionLabel = resources.getString(R.string.ai_editor_undo),
                            duration = SnackbarDuration.Long,
                        )
                    if (result == SnackbarResult.ActionPerformed) composerText.setContent(effect.original)
                }
            }
        }
    }
    return if (available) { text -> viewModel.onEvent(AiEditorEvent.Open(text)) } else null
}

@Composable
private fun aiEditor(chatId: Long): AiEditorViewModel =
    hiltViewModel<AiEditorViewModel, AiEditorViewModel.Factory>(key = "ai-editor-$chatId") { it.create(chatId) }
