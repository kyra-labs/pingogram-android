package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

/** The items of [actions] in the bottom sheet ([MessageActionsBottomSheet]), each with its [late] way in. */
@Composable
internal fun ActionItems(
    actions: List<MessageAction>,
    late: (MessageAction) -> Modifier,
    onChoose: (MessageAction) -> Unit,
) {
    actions.forEach { action ->
        key(action) { ActionItem(action, late(action), onClick = { onChoose(action) }) }
    }
}

/** One action: its icon and label in a clickable list item on the sheet's color; reporting and deleting in `error`. */
@Composable
private fun ActionItem(
    action: MessageAction,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val destructive = action.isDestructive
    val scheme = MaterialTheme.colorScheme
    ListItem(
        onClick = onClick,
        modifier = modifier,
        leadingContent = { Icon(painterResource(action.icon), contentDescription = null) },
        colors =
            ListItemDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = if (destructive) scheme.error else scheme.onSurface,
                leadingContentColor = if (destructive) scheme.error else scheme.onSurfaceVariant,
            ),
    ) {
        Text(stringResource(action.label))
    }
}
