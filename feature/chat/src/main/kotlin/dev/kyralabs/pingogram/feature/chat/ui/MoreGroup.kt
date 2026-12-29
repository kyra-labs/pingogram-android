package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.collections.immutable.ImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The floating menu's last group ([MessageActionsMenu]): "More", the horizontal dots before it and the arrow at its
 * end, and once a tap opens it the [actions] the user switched off, in the same group.
 */
@Composable
internal fun MoreGroup(
    actions: ImmutableList<MessageAction>,
    more: MoreState,
    shapes: MenuGroupShapes,
    modifier: Modifier,
    onAction: (MessageAction) -> Unit,
) {
    val count = if (more.isOpen) actions.size + 1 else 1
    DropdownMenuGroup(shapes = shapes, modifier = modifier) {
        DropdownMenuItem(
            onClick = more::toggle,
            text = { Text(stringResource(R.string.message_actions_more)) },
            shape = MenuDefaults.itemShape(0, count).shape,
            modifier = Modifier.fillMaxWidth().expandsMore(more),
            leadingIcon = { Icon(painterResource(UiR.drawable.ic_more_horiz), contentDescription = null) },
            trailingContent = { MoreArrow(more) },
        )
        UnderMore(more, widensMenu = true) {
            val late = rememberLateActions(actions)
            actions.forEachIndexed { index, action ->
                key(action) {
                    MenuAction(action, MenuDefaults.itemShape(index + 1, actions.size + 1).shape, late(action)) {
                        onAction(action)
                    }
                }
            }
        }
    }
}
