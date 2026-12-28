package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import java.text.NumberFormat

/**
 * A row of the chat list as a drawing, as tall as a real one: a plain avatar, bars for the chat's name and its last
 * message, and an unread badge. It holds nothing of the user's.
 */
@Composable
internal fun DemoChatRow(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Row(
        modifier = modifier.padding(horizontal = spacing.large, vertical = spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(spacing.large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(MaterialTheme.sizes.avatarRow)
                .background(VividAvatarPalette.of(AVATAR_ID).container, CircleShape),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            DemoLine(NAME_WIDTH, colors.onSurfaceVariant)
            DemoLine(MESSAGE_WIDTH, colors.outline)
        }
        Badge(containerColor = colors.primary, contentColor = colors.onPrimary) {
            Text(NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(UNREAD))
        }
    }
}

/** Whose avatar color the row has: any id does. */
private const val AVATAR_ID = 4L
private const val UNREAD = 2
private const val NAME_WIDTH = 0.55f
private const val MESSAGE_WIDTH = 0.85f
