package dev.kyralabs.pingogram.feature.settings.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.demo.PictureChoice
import dev.kyralabs.pingogram.feature.settings.ui.demo.PictureChoices
import kotlinx.collections.immutable.persistentListOf

// The Chat appearance page's choices of how the top bar and groups look, each by its picture.

/** "Chat header" (`docs/DESIGN_SYSTEM.md` §13.5): Compact or Detailed, each by a drawn group's top bar. */
@Composable
internal fun ChatHeaderSegment(
    selected: ChatHeaderStyle,
    shapes: ListItemShapes,
    onSelect: (ChatHeaderStyle) -> Unit,
) = PictureSegment(R.string.settings_chat_header, shapes) { modifier ->
    PictureChoices(ChatHeaderChoices, selected, onSelect, modifier) { style, _, chosen ->
        ChatHeaderPicture(style, chosen)
    }
}

private val ChatHeaderChoices =
    persistentListOf(
        PictureChoice(
            ChatHeaderStyle.Compact,
            R.string.settings_chat_header_compact,
            R.string.settings_chat_header_compact_summary,
        ),
        PictureChoice(
            ChatHeaderStyle.Detailed,
            R.string.settings_chat_header_detailed,
            R.string.settings_chat_header_detailed_summary,
        ),
    )

/** "Group bubbles" (§13.6): Default, Tinted or Vibrant, each by the drawn messages of two people. */
@Composable
internal fun GroupBubblesSegment(
    selected: GroupBubbles,
    shapes: ListItemShapes,
    onSelect: (GroupBubbles) -> Unit,
) = PictureSegment(R.string.settings_group_bubbles, shapes) { modifier ->
    PictureChoices(GroupBubblesChoices, selected, onSelect, modifier) { bubbles, _, chosen ->
        GroupBubblesPicture(bubbles, chosen)
    }
}

private val GroupBubblesChoices =
    persistentListOf(
        PictureChoice(
            GroupBubbles.Default,
            R.string.settings_group_bubbles_default,
            R.string.settings_group_bubbles_default_summary,
        ),
        PictureChoice(
            GroupBubbles.Tinted,
            R.string.settings_group_bubbles_tinted,
            R.string.settings_group_bubbles_tinted_summary,
        ),
        // Kept under the old key, so the translations of "Vivid" stay.
        PictureChoice(
            GroupBubbles.Vibrant,
            R.string.settings_group_bubbles_vivid,
            R.string.settings_group_bubbles_vivid_summary,
        ),
    )

/** A setting in one segment: its [title] over its [choices], which keep to the segment's margins. */
@Composable
private fun PictureSegment(
    @StringRes title: Int,
    shapes: ListItemShapes,
    choices: @Composable (Modifier) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    SettingsSegment(shapes) {
        SettingsListItem(shapes = shapes, colors = nestedItemColors()) { Text(stringResource(title)) }
        choices(Modifier.padding(start = spacing.large, end = spacing.large, bottom = spacing.large))
    }
}
