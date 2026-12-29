package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.RadioItem
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroup
import dev.kyralabs.pingogram.feature.settings.ui.SettingsInfoFooter
import dev.kyralabs.pingogram.feature.settings.ui.SettingsPageScaffold
import dev.kyralabs.pingogram.feature.settings.ui.SettingsSegment
import kotlinx.coroutines.launch

/** The Swipe to reply page: hoists [SwipeToReplyPageViewModel] and shows in snackbars what could not be saved. */
@Composable
internal fun SwipeToReplyPageRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SwipeToReplyPageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                // Snackbars queue up; later effects must not wait for them.
                is SwipeToReplyPageEffect.ShowError -> {
                    launch { snackbarHostState.showSnackbar(errorMessage(resources, effect.error, showErrorDetails)) }
                }
            }
        }
    }
    SwipeToReplyPage(state, viewModel::onEvent, onBack, modifier, snackbarHostState)
}

/**
 * Settings → Chats → Swipe to reply (`docs/DESIGN_SYSTEM.md` §13.10 "Swipe to reply", owner decision 2026-12-28): which
 * way a message is swiped to reply to it, or that it isn't, and why one would change it.
 */
@Composable
internal fun SwipeToReplyPage(
    state: SwipeToReplyPageUiState,
    onEvent: (SwipeToReplyPageEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    SettingsPageScaffold(
        title = stringResource(R.string.settings_swipe_to_reply),
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) {
        if (state.direction == null) {
            val loading = stringResource(R.string.settings_appearance_loading)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                DelayedLoadingIndicator(Modifier.semantics { contentDescription = loading })
            }
        } else {
            DirectionGroup(state.direction) { onEvent(SwipeToReplyPageEvent.SetDirection(it)) }
            SettingsInfoFooter(stringResource(R.string.settings_swipe_to_reply_info))
        }
    }
}

/**
 * The ways a message can be swiped, the one toward the end first, and off, which says how to reply then; above them
 * what the [chosen] one does ([SwipeToReplyDemo]).
 */
@Composable
private fun DirectionGroup(
    chosen: SwipeToReplyDirection,
    onChoose: (SwipeToReplyDirection) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    SettingsGroup(rowsModifier = Modifier.selectableGroup()) {
        item { shapes ->
            SettingsSegment(shapes) { SwipeToReplyDemo(chosen, Modifier.padding(MaterialTheme.spacing.large)) }
        }
        SwipeToReplyDirection.entries.forEach { direction ->
            item(key = direction) { shapes ->
                val replyInstead = stringResource(R.string.settings_swipe_to_reply_off_text)
                RadioItem(
                    label = stringResource(direction.nameRes(layoutDirection)),
                    selected = direction == chosen,
                    enabled = true,
                    shapes = shapes,
                    onClick = {
                        if (direction != chosen) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onChoose(direction)
                        }
                    },
                    summary = replyInstead.takeIf { direction == SwipeToReplyDirection.Off },
                )
            }
        }
    }
}

@PingogramPreviews
@Composable
private fun SwipeToReplyPagePreview() {
    PingogramPreview { SwipeToReplyPage(SwipeToReplyPageUiState(SwipeToReplyDirection.TowardEnd), {}, {}) }
}

@PingogramPreviews
@Composable
private fun SwipeToReplyPageLoadingPreview() {
    PingogramPreview { SwipeToReplyPage(SwipeToReplyPageUiState(), {}, {}) }
}
