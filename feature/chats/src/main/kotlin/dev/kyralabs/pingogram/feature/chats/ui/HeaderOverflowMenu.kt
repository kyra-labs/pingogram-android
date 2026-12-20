package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import dev.kyralabs.pingogram.core.ui.theme.unreadBadgeColors
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Chats header's overflow menu (`docs/DESIGN_SYSTEM.md` §6 "Chat list top bar"), the app's expressive menu as the
 * Mentions & replies button's long press has it: one [DropdownMenuGroup] listing the header's buttons that did not
 * fit ([items]), each with its symbol, its label and its count, and right after Mentions & replies, while chats have
 * unread mentions, "Mark all mentions as read". A tap closes the menu first.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeaderOverflowMenu(
    expanded: Boolean,
    items: () -> List<HeaderButton>,
    parts: HeaderButtonParts,
    onDismiss: () -> Unit,
) {
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        val buttons = items()
        val markAll = HeaderButton.Mentions in buttons && parts.summary().mentionChats > 0
        val count = buttons.size + if (markAll) 1 else 0
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
            buttons.forEachIndexed { index, item ->
                // The mark-all item takes a place after Mentions & replies, moving those after it down one.
                val mentionsAt = buttons.indexOf(HeaderButton.Mentions)
                val position = if (markAll && index > mentionsAt) index + 1 else index
                HeaderMenuItem(item, parts, MenuDefaults.itemShape(position, count).shape) {
                    onDismiss()
                    parts.openFromMenu(item)
                }
                if (markAll && item == HeaderButton.Mentions) {
                    MarkAllMentionsItem(MenuDefaults.itemShape(position + 1, count).shape) {
                        onDismiss()
                        parts.onMarkAllMentionsRead()
                    }
                }
            }
        }
    }
}

/** [item] in the overflow menu: its symbol, its label and its count, if it has one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeaderMenuItem(
    item: HeaderButton,
    parts: HeaderButtonParts,
    shape: Shape,
    onClick: () -> Unit,
) {
    val resources = LocalResources.current
    val label =
        when (item) {
            HeaderButton.Archive -> stringResource(R.string.chat_list_archived_chats)
            HeaderButton.Mentions -> stringResource(R.string.mentions_title)
            HeaderButton.Drafts -> stringResource(R.string.drafts_title)
            HeaderButton.Unanswered -> stringResource(R.string.unanswered_title)
            HeaderButton.Downloads -> downloadsLabel(LocalHeaderDownloads.current(), resources)
            HeaderButton.Proxy -> stringResource(R.string.chat_list_proxy_on)
        }
    val count = parts.count(item)
    DropdownMenuItem(
        onClick = onClick,
        text = { Text(label) },
        shape = shape,
        leadingIcon = { Icon(painterResource(item.icon), contentDescription = null) },
        trailingContent = if (count > 0) ({ MenuCount(item, count) }) else null,
    )
}

/** "Mark all mentions as read", as the Mentions & replies button's long-press menu has it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MarkAllMentionsItem(
    shape: Shape,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        onClick = onClick,
        text = { Text(stringResource(R.string.mentions_mark_all_as_read)) },
        shape = shape,
        leadingIcon = { Icon(painterResource(UiR.drawable.ic_mark_chat_read), contentDescription = null) },
    )
}

/** [item]'s count in its menu item: the archive's muted, as its button's, the mentions' `primary`. */
@Composable
private fun MenuCount(
    item: HeaderButton,
    count: Int,
) {
    val resources = LocalResources.current
    val archive = item == HeaderButton.Archive
    val (container, content) = MaterialTheme.colorScheme.unreadBadgeColors(muted = archive)
    val plural = if (archive) R.plurals.chat_list_a11y_unread_chats else R.plurals.mentions_a11y_unread_chats
    val description = resources.getQuantityString(plural, count, count)
    Badge(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        containerColor = container,
        contentColor = content,
    ) { Text(unreadCountText(count)) }
}

/** [HeaderButton]'s symbol, as its button has it (Downloads' without its ring). */
private val HeaderButton.icon: Int
    get() =
        when (this) {
            HeaderButton.Archive -> UiR.drawable.ic_archive
            HeaderButton.Mentions -> UiR.drawable.ic_alternate_email
            HeaderButton.Drafts -> UiR.drawable.ic_description
            HeaderButton.Unanswered -> UiR.drawable.ic_reply
            HeaderButton.Downloads -> UiR.drawable.ic_download
            HeaderButton.Proxy -> UiR.drawable.ic_vpn_lock
        }
