package dev.kyralabs.pingogram.feature.settings.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoFrame
import dev.kyralabs.pingogram.feature.settings.ui.demo.PlayOnPick
import dev.kyralabs.pingogram.feature.settings.ui.demo.SwitchDemo
import dev.kyralabs.pingogram.core.notifications.R as NotificationsR

/**
 * What "Message previews" does (`docs/DESIGN_SYSTEM.md` §13.10): a drawn notification that says what a sample friend
 * wrote or, unless [showPreview], what a real one says then. One crossfades into the other. Unless [enabled] it is as
 * faint as its disabled row.
 */
@Composable
internal fun MessagePreviewDemo(
    showPreview: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val demo = remember(motion) { SwitchDemo(showPreview, motion.defaultEffectsSpec()) }
    PlayOnPick(demo, showPreview)
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    DemoFrame(modifier.alpha(if (enabled) 1f else settingsRowColors().disabledContentColor.alpha)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceContainerHighest)
                    .padding(spacing.small)
                    .background(colors.surface, MaterialTheme.shapes.medium)
                    .padding(spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val avatar = VividAvatarPalette.of(AVATAR_ID).container
            Box(Modifier.size(MaterialTheme.sizes.avatarSmall).background(avatar, CircleShape))
            Column(Modifier.weight(1f)) {
                NotificationTitle()
                Box {
                    NotificationText(R.string.settings_color_theme_sample_preview) { demo.shown }
                    NotificationText(NotificationsR.string.notification_new_message) { 1f - demo.shown }
                }
            }
        }
    }
}

/** Who wrote, and when. */
@Composable
private fun NotificationTitle() {
    Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        Text(
            text = stringResource(R.string.settings_color_theme_sample_name),
            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(R.string.settings_notifications_preview_sample_time),
            modifier = Modifier.alignByBaseline(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** One of the two texts of the notification, as opaque as [opacity] says while it draws. */
@Composable
private fun NotificationText(
    @StringRes text: Int,
    opacity: () -> Float,
) {
    Text(
        text = stringResource(text),
        modifier = Modifier.graphicsLayer { alpha = opacity() },
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Whose avatar color the friend has: any id does. */
private const val AVATAR_ID = 2L
