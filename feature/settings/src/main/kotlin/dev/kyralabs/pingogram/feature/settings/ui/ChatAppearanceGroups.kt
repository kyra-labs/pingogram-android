package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import kotlinx.collections.immutable.persistentListOf

// The Chat appearance page's choices of how the top bar and groups look.

/**
 * "Chat header" (`docs/DESIGN_SYSTEM.md` §13.5) in one segment: its name over what the chosen style shows, then Compact
 * and Detailed as a connected button group ([ChoiceRow]).
 */
@Composable
internal fun ChatHeaderSegment(
    selected: ChatHeaderStyle,
    shapes: ListItemShapes,
    onSelect: (ChatHeaderStyle) -> Unit,
) {
    SettingsSegment(shapes) {
        SettingsListItem(
            shapes = shapes,
            supportingContent = { Text(stringResource(selected.summaryRes())) },
            colors = nestedItemColors(),
        ) {
            Text(stringResource(R.string.settings_chat_header))
        }
        ChoiceRow(
            options = ChatHeaderOptions,
            selected = selected,
            label = { stringResource(it.labelRes()) },
            onSelect = onSelect,
            contentPadding =
                PaddingValues(
                    start = MaterialTheme.spacing.large,
                    end = MaterialTheme.spacing.large,
                    bottom = MaterialTheme.spacing.large,
                ),
        )
    }
}

private val ChatHeaderOptions = persistentListOf(ChatHeaderStyle.Compact, ChatHeaderStyle.Detailed)

private fun ChatHeaderStyle.labelRes(): Int =
    when (this) {
        ChatHeaderStyle.Compact -> R.string.settings_chat_header_compact
        ChatHeaderStyle.Detailed -> R.string.settings_chat_header_detailed
    }

private fun ChatHeaderStyle.summaryRes(): Int =
    when (this) {
        ChatHeaderStyle.Compact -> R.string.settings_chat_header_compact_summary
        ChatHeaderStyle.Detailed -> R.string.settings_chat_header_detailed_summary
    }

/**
 * "Group bubbles" (§13.6) in one segment: its name over what the chosen option does, then Default, Tinted and Vibrant
 * as a connected button group ([ChoiceRow]).
 */
@Composable
internal fun GroupBubblesSegment(
    selected: GroupBubbles,
    shapes: ListItemShapes,
    onSelect: (GroupBubbles) -> Unit,
) {
    SettingsSegment(shapes) {
        SettingsListItem(
            shapes = shapes,
            supportingContent = { Text(stringResource(selected.summaryRes())) },
            colors = nestedItemColors(),
        ) {
            Text(stringResource(R.string.settings_group_bubbles))
        }
        ChoiceRow(
            options = GroupBubbleOptions,
            selected = selected,
            label = { stringResource(it.labelRes()) },
            onSelect = onSelect,
            contentPadding =
                PaddingValues(
                    start = MaterialTheme.spacing.large,
                    end = MaterialTheme.spacing.large,
                    bottom = MaterialTheme.spacing.large,
                ),
        )
    }
}

private val GroupBubbleOptions = persistentListOf(GroupBubbles.Default, GroupBubbles.Tinted, GroupBubbles.Vibrant)

private fun GroupBubbles.labelRes(): Int =
    when (this) {
        GroupBubbles.Default -> R.string.settings_group_bubbles_default
        GroupBubbles.Tinted -> R.string.settings_group_bubbles_tinted
        GroupBubbles.Vibrant -> R.string.settings_group_bubbles_vivid
    }

private fun GroupBubbles.summaryRes(): Int =
    when (this) {
        GroupBubbles.Default -> R.string.settings_group_bubbles_default_summary

        GroupBubbles.Tinted -> R.string.settings_group_bubbles_tinted_summary

        // Kept under the old key, so the translations of "Vivid" stay.
        GroupBubbles.Vibrant -> R.string.settings_group_bubbles_vivid_summary
    }
