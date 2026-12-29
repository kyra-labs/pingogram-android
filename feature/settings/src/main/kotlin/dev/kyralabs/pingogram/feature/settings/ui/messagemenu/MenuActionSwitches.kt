package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroup
import dev.kyralabs.pingogram.feature.settings.ui.SwitchItem

/**
 * "Actions in the menu" on the Message menu page: a switch for each [MessageMenuItem], in the menu's order and with its
 * icon there; what is off is under "More". "Listen" is there only while messages can be listened to.
 */
@Composable
internal fun MenuActionSwitches(
    state: MessageMenuPageUiState,
    onEvent: (MessageMenuPageEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsGroup(
        modifier = modifier,
        title = stringResource(R.string.settings_message_menu_actions),
        footer = stringResource(R.string.settings_message_menu_actions_info),
    ) {
        MessageMenuItem.entries.filter { state.listens || it != MessageMenuItem.Listen }.forEach { item ->
            item(key = item) { shapes ->
                SwitchItem(
                    title = stringResource(item.nameRes),
                    summary = item.summaryRes?.let { stringResource(it) },
                    checked = item !in state.switchedOff,
                    shapes = shapes,
                    icon = item.iconRes,
                    onCheckedChange = { onEvent(MessageMenuPageEvent.SetShown(item, it)) },
                )
            }
        }
    }
}
