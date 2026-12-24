package dev.kyralabs.pingogram.feature.chats.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The selection toolbar (`REQUIREMENTS.md` FR-L8, `docs/DESIGN_SYSTEM.md` §6): an expressive
 * [HorizontalFloatingToolbar] in vibrant colors with one [IconButton] per action on the selected chats, named by its
 * label for screen readers and in a [PlainTooltip] on a long press or hover. "Add to folder" ([onAddToFolder]), where
 * the user has folders, comes before the last, which deletes. Six buttons fit the narrowest phones at any font scale,
 * as icons do not grow with it.
 */
@Composable
internal fun SelectionToolbar(
    actions: ImmutableList<ChatRowAction>,
    onAction: (ChatRowAction) -> Unit,
    modifier: Modifier = Modifier,
    onAddToFolder: (() -> Unit)? = null,
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
    ) {
        actions.forEachIndexed { index, action ->
            if (onAddToFolder != null && index == actions.lastIndex) {
                ToolbarButton(
                    icon = UiR.drawable.ic_create_new_folder,
                    label = stringResource(R.string.chat_list_action_add_to_folder),
                    onClick = onAddToFolder,
                )
            }
            ToolbarButton(action.icon, stringResource(action.label), onClick = { onAction(action) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolbarButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(painter = painterResource(icon), contentDescription = label)
        }
    }
}

/**
 * Where the selection toolbar floats: at the bottom center, where the floating navigation bar is in compact windows
 * (which hides meanwhile), at the bottom of the list on larger ones. It slides in and out as the navigation bar does,
 * on the motion scheme's springs, and shrinks with a predictive back gesture ([backProgress], 0 to 1) that leaves
 * selection mode.
 */
@Composable
internal fun SelectionToolbarHost(
    selection: ChatSelection?,
    backProgress: () -> Float,
    onAction: (ChatRowAction) -> Unit,
    modifier: Modifier = Modifier,
    onAddToFolder: (() -> Unit)? = null,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        // The toolbar changes its actions in place; only entering and leaving selection mode animates.
        targetState = selection?.actions,
        modifier =
            modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
                .predictiveBackScale(backProgress),
        transitionSpec = {
            slideInVertically(
                motionScheme.defaultSpatialSpec(),
            ) { it } + fadeIn(motionScheme.defaultEffectsSpec()) togetherWith
                slideOutVertically(
                    motionScheme.fastSpatialSpec(),
                ) { it } + fadeOut(motionScheme.fastEffectsSpec()) using
                null
        },
        contentAlignment = Alignment.BottomCenter,
        label = "selectionToolbar",
        contentKey = { it != null },
    ) { actions ->
        if (actions != null) SelectionToolbar(actions, onAction, onAddToFolder = onAddToFolder)
    }
}

@PingogramPreviews
@Composable
private fun SelectionToolbarPreview() {
    PingogramPreview {
        SelectionToolbar(
            actions =
                persistentListOf(
                    ChatRowAction.Pin,
                    ChatRowAction.Mute,
                    ChatRowAction.MarkAsRead,
                    ChatRowAction.Archive,
                    ChatRowAction.Delete,
                ),
            onAction = {},
            onAddToFolder = {},
        )
    }
}
