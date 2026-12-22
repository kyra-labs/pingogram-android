package dev.kyralabs.pingogram.feature.media.storypost

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.component.StateCrossfade
import dev.kyralabs.pingogram.core.ui.theme.effectsEnter
import dev.kyralabs.pingogram.core.ui.theme.effectsExit
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/** The shown item, as large as the room allows ([ShownPick]), or a loading indicator while the first is being added. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShownItem(
    state: NewStoryUiState,
    canEdit: Boolean,
    onEvent: (NewStoryEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Another item shown, or its photo edited, crossfades into its place on the effects springs.
    StateCrossfade(
        targetState = state.shown,
        modifier =
            modifier
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentKey = { it?.let { pick -> pick.key to pick.image } },
        label = "shownItem",
    ) { shown ->
        Box(Modifier.fillMaxSize()) {
            when {
                shown != null -> {
                    ShownPick(shown, number = state.items.indexOf(shown) + 1, canEdit, onEvent)
                }

                state.preparing > 0 -> {
                    LoadingIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

/**
 * [pick] with its [number], "Edited" once it is or a video's length, "Remove from story" and, for a photo with
 * [canEdit], "Edit": it gives way to a loading indicator while an edit is being applied. An item being removed fades
 * out without its number, which it no longer has (0).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.ShownPick(
    pick: StoryPick,
    number: Int,
    canEdit: Boolean,
    onEvent: (NewStoryEvent) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val enter = effectsEnter(MaterialTheme.motionScheme)
    val exit = effectsExit(MaterialTheme.motionScheme)
    ItemImage(pick.image, Modifier.fillMaxSize())
    if (number > 0) NumberBadge(number, large = true, Modifier.align(Alignment.TopStart).padding(spacing.medium))
    val label = Modifier.align(Alignment.BottomStart).padding(spacing.medium)
    if (pick.isVideo) DurationLabel(pick.durationSeconds, label)
    if (pick.isEdited) MediaLabel(stringResource(R.string.new_story_edited), label)
    AnimatedVisibility(pick.isApplying, Modifier.align(Alignment.Center), enter, exit) {
        // In its container, as it is over the photo (Material's rule), whose colors could be the indicator's.
        ContainedLoadingIndicator()
    }
    Row(
        Modifier.align(Alignment.TopEnd).padding(spacing.small),
        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
    ) {
        AnimatedVisibility(canEdit && pick.canBeEdited, enter = enter, exit = exit) {
            ShownPickButton(UiR.drawable.ic_edit, R.string.new_story_edit) { onEvent(NewStoryEvent.Edit(pick.key)) }
        }
        ShownPickButton(UiR.drawable.ic_delete, R.string.new_story_remove) { onEvent(NewStoryEvent.Remove(pick.key)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShownPickButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        Icon(painterResource(icon), stringResource(label))
    }
}
