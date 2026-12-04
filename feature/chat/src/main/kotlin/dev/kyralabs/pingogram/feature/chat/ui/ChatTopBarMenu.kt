package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.listen.LocalListenToUnread
import dev.kyralabs.pingogram.core.ui.R as UiR

// The conversation's "More options" (`docs/DESIGN_SYSTEM.md` §13.5).

/**
 * An action of the conversation's top bar or of its "More options", such as search or a forum's "New topic" and a
 * topic's "Manage topic". Where it has a [menu], a tap opens it, anchored to what was tapped, in place of [onClick].
 */
@Immutable
internal class BarAction(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    val onClick: () -> Unit = {},
    val menu: (@Composable (expanded: Boolean, onDismiss: () -> Unit) -> Unit)? = null,
)

/**
 * What "More options" offers for [header]'s chat, in its order: search ([onSearch]) in every chat, the info page
 * ([onOpenInfo]) and a channel's "Listen to unread posts" ([LocalListenToUnread]).
 */
@Composable
internal fun moreItems(
    header: ChatHeader,
    onSearch: (() -> Unit)?,
    onOpenInfo: (() -> Unit)?,
): List<BarAction> {
    val listen = LocalListenToUnread.current.takeIf { header.isChannel }
    return buildList {
        onSearch?.let { add(BarAction(R.string.search_open, UiR.drawable.ic_search, onClick = it)) }
        onOpenInfo?.let {
            val label = if (header.isChannel) R.string.chat_channel_info else R.string.chat_group_info
            add(BarAction(label, UiR.drawable.ic_info, onClick = it))
        }
        listen?.let { add(BarAction(R.string.listen_unread, UiR.drawable.ic_graphic_eq, onClick = it)) }
    }
}

/** "More options" with [items] in their order, in an expressive [DropdownMenuPopup]; nothing when there are none. */
@Composable
internal fun MoreMenu(items: List<BarAction>) {
    if (items.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box {
        TonalBarButton(R.string.chat_more_options, UiR.drawable.ic_more_vert) { expanded = true }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                items.forEachIndexed { index, item ->
                    DropdownMenuItem(
                        text = { Text(stringResource(item.label)) },
                        onClick = {
                            expanded = false
                            item.onClick()
                        },
                        shape = MenuDefaults.itemShape(index, items.size).shape,
                        leadingIcon = { Icon(painterResource(item.icon), contentDescription = null) },
                    )
                }
            }
        }
    }
}

/** [action] as a filled tonal icon button of the top bar; its menu, where it has one, anchored to it. */
@Composable
internal fun BarActionButton(action: BarAction) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TonalBarButton(action.label, action.icon) { if (action.menu != null) expanded = true else action.onClick() }
        action.menu?.invoke(expanded) { expanded = false }
    }
}

/** A filled tonal icon button with the expressive press shapes, as every button of the conversation's top bar. */
@Composable
internal fun TonalBarButton(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        Icon(painter = painterResource(icon), contentDescription = stringResource(label))
    }
}

/** A channel's notifications on and off, a filled tonal toggle. */
@Composable
internal fun MuteToggle(
    isMuted: Boolean,
    onSetMuted: (Boolean) -> Unit,
) {
    FilledTonalIconToggleButton(
        checked = !isMuted,
        onCheckedChange = { notify -> onSetMuted(!notify) },
        shapes = IconButtonDefaults.toggleableShapes(),
    ) {
        Icon(
            painter =
                painterResource(if (isMuted) UiR.drawable.ic_notifications_off else UiR.drawable.ic_notifications),
            contentDescription = stringResource(R.string.chat_notifications),
        )
    }
}
