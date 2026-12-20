package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.component.CallButtonMenu
import dev.kyralabs.pingogram.core.ui.component.LocalCallStarter
import dev.kyralabs.pingogram.core.ui.component.RoundMenuButton
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.profile.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The profile's top bar actions (owner decisions 2026-11-15, board 24): "Call" once the bar collapsed past half way,
 * where the user can be called (not a bot, oneself or a deleted account; the voice and video menu where both are
 * possible, [CallButtonMenu]), a tonal circle ([RoundCallButton]) fading in and out on the effects springs; then
 * "More options" (⋮, a tonal circle, [RoundMenuButton]), an expressive [DropdownMenuPopup] with "Secret chat", where
 * the user may start one.
 */
@Composable
internal fun ProfileTopBarActions(
    actions: ProfileActions,
    collapsed: Boolean,
    onEvent: (ProfileEvent) -> Unit,
) {
    val calls = LocalCallStarter.current
    val callUserId = actions.callUserId
    val motion = MaterialTheme.motionScheme
    if (calls != null && callUserId != null) {
        AnimatedVisibility(
            visible = collapsed,
            enter = fadeIn(motion.defaultEffectsSpec()),
            exit = fadeOut(motion.fastEffectsSpec()),
        ) {
            CallButtonMenu(userId = callUserId, calls = calls) { onClick, menu -> RoundCallButton(onClick, menu) }
        }
    }
    if (actions.canStartSecretChat) MoreOptions(actions, onEvent)
}

/**
 * "Call" as a tonal circle, as back and "More options" beside it: a [FilledTonalIconButton] in Material's 40 dp
 * icon-button container, laid out as its 48 dp touch target, whose shape morphs on press, with "Call" as its name and
 * tooltip. [modifier] anchors its menu.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RoundCallButton(
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val label = stringResource(R.string.profile_action_call)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        FilledTonalIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(painter = painterResource(UiR.drawable.ic_call), contentDescription = label)
        }
    }
}

/** "More options" (⋮) and its menu: "Secret chat", waiting while one is being started. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MoreOptions(
    actions: ProfileActions,
    onEvent: (ProfileEvent) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    // Its circle ends on the window margin, as back's starts on it: the bar's extraSmall, this and the extraSmall its
    // 48 dp touch target leaves around the circle. The menu is anchored to the button alone.
    Box(Modifier.padding(end = MaterialTheme.spacing.small)) {
        Box {
            RoundMenuButton(stringResource(R.string.profile_more_options), onClick = { open = true })
            DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                    DropdownMenuItem(
                        onClick = {
                            open = false
                            onEvent(ProfileEvent.StartSecretChat)
                        },
                        text = { Text(stringResource(R.string.profile_action_secret_chat)) },
                        leadingIcon = { Icon(painterResource(UiR.drawable.ic_lock), contentDescription = null) },
                        enabled = !actions.isStartingSecretChat,
                        shape = MenuDefaults.itemShape(0, 1).shape,
                    )
                }
            }
        }
    }
}
