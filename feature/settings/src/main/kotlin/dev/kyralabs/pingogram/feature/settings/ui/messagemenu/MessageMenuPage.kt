package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.RadioItem
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroup
import dev.kyralabs.pingogram.feature.settings.ui.SettingsInfoFooter
import dev.kyralabs.pingogram.feature.settings.ui.SettingsPageScaffold
import kotlinx.coroutines.launch

/** The Message menu page: hoists [MessageMenuPageViewModel] and shows in snackbars what could not be saved. */
@Composable
internal fun MessageMenuPageRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MessageMenuPageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                // Snackbars queue up; later effects must not wait for them.
                is MessageMenuPageEffect.ShowError -> {
                    launch { snackbarHostState.showSnackbar(errorMessage(resources, effect.error, showErrorDetails)) }
                }
            }
        }
    }
    MessageMenuPage(state, viewModel::onEvent, onBack, modifier, snackbarHostState)
}

/**
 * Settings → Chats → Message menu (`docs/DESIGN_SYSTEM.md` §13.10 "Message menu", owner decision 2026-12-28): where a
 * message's menu opens, and when it always opens from the bottom.
 */
@Composable
internal fun MessageMenuPage(
    state: MessageMenuPageUiState,
    onEvent: (MessageMenuPageEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    SettingsPageScaffold(
        title = stringResource(R.string.settings_message_menu),
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) {
        if (state.style == null) {
            val loading = stringResource(R.string.settings_appearance_loading)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                DelayedLoadingIndicator(Modifier.semantics { contentDescription = loading })
            }
        } else {
            val haptics = LocalHapticFeedback.current
            SettingsGroup(rowsModifier = Modifier.selectableGroup()) {
                MessageMenuStyle.entries.forEach { style ->
                    item(key = style) { shapes ->
                        RadioItem(
                            label = stringResource(style.nameRes),
                            selected = style == state.style,
                            enabled = true,
                            shapes = shapes,
                            onClick = {
                                if (style != state.style) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onEvent(MessageMenuPageEvent.SetStyle(style))
                                }
                            },
                            summary = stringResource(style.textRes),
                        )
                    }
                }
            }
            SettingsInfoFooter(stringResource(R.string.settings_message_menu_info))
        }
    }
}

@PingogramPreviews
@Composable
private fun MessageMenuPagePreview() {
    PingogramPreview { MessageMenuPage(MessageMenuPageUiState(MessageMenuStyle.NextToMessage), {}, {}) }
}

@PingogramPreviews
@Composable
private fun MessageMenuPageLoadingPreview() {
    PingogramPreview { MessageMenuPage(MessageMenuPageUiState(), {}, {}) }
}
