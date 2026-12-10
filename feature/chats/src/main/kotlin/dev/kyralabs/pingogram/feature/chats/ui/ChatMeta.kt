package dev.kyralabs.pingogram.feature.chats.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.unreadBadgeColors
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The end of a row: the time with the state of the current user's last message, over the unread badges or the pin.
 * Without [showTime] (large font scales, [timeOnPreviewLine]), only the state over the badges, a narrow column that
 * leaves the title its line. An unread chat that is not muted shows its time in `primary` (§13.3). On a [highlighted]
 * (selected or open) row's `secondaryContainer` the accents take `onSecondaryContainer`, as `primary` and `error` fall
 * under 3:1 there (§2.2). Screen readers get the row's description instead.
 */
@Composable
internal fun ChatMeta(
    item: ChatListItemModel,
    showTime: Boolean = true,
    highlighted: Boolean = false,
) {
    Column(
        modifier = Modifier.clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        horizontalAlignment = Alignment.End,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item.outgoingStatus?.let { OutgoingStatusIcon(it, highlighted) }
            if (showTime) {
                // The time of an unread chat that is not muted: `primary`, emphasized (§13.3).
                val hot = item.isUnread && !item.isMuted
                val typography = MaterialTheme.typography
                val colors = MaterialTheme.colorScheme
                Text(
                    text = item.time,
                    color =
                        when {
                            !hot -> colors.onSurfaceVariant
                            highlighted -> colors.onSecondaryContainer
                            else -> colors.primary
                        },
                    maxLines = 1,
                    style = (if (hot) typography.labelSmallEmphasized else typography.labelSmall).userContent,
                )
            }
        }
        UnreadBadges(item, showsKeyword = showTime, highlighted = highlighted)
    }
}

/**
 * Whether rows show their time at the start of the preview's line instead of above the badges: at font scales of
 * [LARGE_FONT_SCALE] and more, where the time, the widest part of the end column, would take a third of the title's
 * line. The same for every row, so the list stays even.
 */
@Composable
@ReadOnlyComposable
internal fun timeOnPreviewLine(): Boolean = isLargeFontScale()

/** Whether the font scale is [LARGE_FONT_SCALE] or more, where the chat list rearranges what would be cut. */
@Composable
@ReadOnlyComposable
internal fun isLargeFontScale(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

/**
 * A clock while sending, an error when it failed, one check once sent, two in `primary` once read; on a [highlighted]
 * row the error and the read checks in `onSecondaryContainer`.
 */
@Composable
private fun OutgoingStatusIcon(
    status: OutgoingStatus,
    highlighted: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val (icon, tint) =
        when (status) {
            OutgoingStatus.Pending -> {
                UiR.drawable.ic_schedule to colors.onSurfaceVariant
            }

            OutgoingStatus.Failed -> {
                UiR.drawable.ic_error to
                    if (highlighted) colors.onSecondaryContainer else colors.error
            }

            OutgoingStatus.Sent -> {
                UiR.drawable.ic_done to colors.onSurfaceVariant
            }

            OutgoingStatus.Read -> {
                UiR.drawable.ic_done_all to
                    if (highlighted) colors.onSecondaryContainer else colors.primary
            }
        }
    InlineIcon(icon, tint, MaterialTheme.sizes.inlineIconSmall)
}

/**
 * Reactions, mentions and the unread count as badges in [unreadBadgeColors], muted ones apart from a [highlighted]
 * row's container too (a forum's topics with unread messages instead of its messages, [UnreadTopicsBadge]); a dot for a
 * chat marked as unread; the pin of a pinned chat with nothing unread.
 */
@Composable
private fun UnreadBadges(
    item: ChatListItemModel,
    showsKeyword: Boolean,
    highlighted: Boolean,
) {
    val (container, content) = MaterialTheme.colorScheme.unreadBadgeColors(item.isMuted, onSelectedRow = highlighted)
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // At large font scales the chip moves under the preview (RowSupporting), so the title keeps its line.
        item.keyword?.takeIf { showsKeyword }?.let { KeywordChip(it) }
        if (item.hasUnreadReactions) {
            Badge(containerColor = container, contentColor = content) { BadgeIcon(UiR.drawable.ic_favorite_filled) }
        }
        if (item.hasUnreadMention) {
            Badge(containerColor = container, contentColor = content) { BadgeIcon(UiR.drawable.ic_alternate_email) }
        }
        val topics = item.unreadTopicCount
        when {
            topics != null -> {
                UnreadTopicsBadge(topics, container, content)
            }

            item.unreadCount > 0 -> {
                Badge(containerColor = container, contentColor = content) { Text(unreadCountText(item.unreadCount)) }
            }

            item.isMarkedAsUnread -> {
                Badge(containerColor = container)
            }

            item.isPinned && !item.hasUnreadMention && !item.hasUnreadReactions -> {
                InlineIcon(
                    UiR.drawable.ic_push_pin,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.sizes.inlineIconSmall,
                )
            }
        }
    }
}

/**
 * The word of the user's keyword alerts a chat of the "Keyword alerts" tab matched (board 30): the tag and the word on
 * a `tertiaryContainer` pill (the board's gold), at most `sizes.rowChipMaxWidth` wide at the row's end ([capped]),
 * the word ellipsized.
 */
@Composable
internal fun KeywordChip(
    word: String,
    capped: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Badge(
        modifier = if (capped) Modifier.widthIn(max = MaterialTheme.sizes.rowChipMaxWidth) else Modifier,
        containerColor = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
    ) {
        BadgeIcon(UiR.drawable.ic_sell)
        Text(
            text = word,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmallEmphasized.userContent,
        )
    }
}

@Composable
private fun BadgeIcon(
    @DrawableRes icon: Int,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(MaterialTheme.sizes.badgeIcon),
    )
}

/** The count, capped at "999+" so the badge stays small. */
@Composable
@ReadOnlyComposable
internal fun unreadCountText(count: Int): String =
    if (count > MAX_UNREAD_SHOWN) {
        stringResource(R.string.chat_list_unread_overflow, MAX_UNREAD_SHOWN)
    } else {
        stringResource(R.string.chat_list_unread_count, count)
    }

private const val MAX_UNREAD_SHOWN = 999

/** 150%: from here on the time moves to the preview's line ([timeOnPreviewLine]). */
private const val LARGE_FONT_SCALE = 1.5f
