package dev.kyralabs.pingogram.feature.settings.ui.chats

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.ChoiceRow
import dev.kyralabs.pingogram.feature.settings.ui.SettingsListItem
import dev.kyralabs.pingogram.feature.settings.ui.SettingsSegment
import dev.kyralabs.pingogram.feature.settings.ui.nestedItemColors
import kotlinx.collections.immutable.toImmutableList

/** "Message menu" (`REQUIREMENTS.md` FR-C6): where a message's actions open, one of [ChoiceRow]'s connected buttons. */
@Composable
internal fun MessageMenuItem(
    style: MessageMenuStyle,
    shapes: ListItemShapes,
    onEvent: (ChatsPageEvent) -> Unit,
) {
    SettingsSegment(shapes) {
        SettingsListItem(
            shapes = ListItemDefaults.shapes(),
            supportingContent = { Text(stringResource(R.string.settings_message_menu_summary)) },
            colors = nestedItemColors(),
        ) {
            Text(stringResource(R.string.settings_message_menu))
        }
        val spacing = MaterialTheme.spacing
        ChoiceRow(
            options = Styles,
            selected = style,
            label = { stringResource(it.labelRes) },
            onSelect = { onEvent(ChatsPageEvent.SetMessageMenu(it)) },
            contentPadding = PaddingValues(start = spacing.large, end = spacing.large, bottom = spacing.large),
        )
    }
}

private val Styles = MessageMenuStyle.entries.toImmutableList()

private val MessageMenuStyle.labelRes: Int
    get() =
        when (this) {
            MessageMenuStyle.NextToMessage -> R.string.settings_message_menu_next_to_message
            MessageMenuStyle.FromBottom -> R.string.settings_message_menu_from_bottom
        }
