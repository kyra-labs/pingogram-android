package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

/** [items], then in a group of their own at the end [destructive] ones in the error role; a tap goes to [onPick]. */
@Composable
internal fun MoreMenuGroups(
    items: List<BarAction>,
    destructive: List<BarAction>,
    onPick: (BarAction) -> Unit,
) {
    val groups = listOf(items, destructive).filter { it.isNotEmpty() }
    groups.forEachIndexed { groupIndex, group ->
        val colors =
            if (group === destructive) {
                val error = MaterialTheme.colorScheme.error
                MenuDefaults.itemColors(textColor = error, leadingIconColor = error)
            } else {
                MenuDefaults.itemColors()
            }
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, groups.size)) {
            group.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = { Text(stringResource(item.label)) },
                    onClick = { onPick(item) },
                    shape = MenuDefaults.itemShape(index, group.size).shape,
                    leadingIcon = { Icon(painterResource(item.icon), contentDescription = null) },
                    colors = colors,
                )
            }
        }
    }
}
