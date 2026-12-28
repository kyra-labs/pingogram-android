package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.movableContentOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * The parts of a profile's header that can show outside the bar too: its picture, name and status. Each is composed
 * once, so moving there and back they keep their state, and a screen reader its place.
 */
@Stable
internal class HeaderParts {
    val picture =
        movableContentOf { header: ProfileHeader, collapsing: Boolean, onOpenPhoto: ((Long) -> Unit)? ->
            ProfileAvatar(header, collapsing, onOpenPhoto)
        }
    val name = movableContentOf { header: ProfileHeader -> ProfileName(header, expanded = true) }
    val status = movableContentOf { header: ProfileHeader -> ProfileSubtitle(header) }
}

/** The expanded row of the bar: the picture, whose shape morphs while [collapsing], above the name. */
@Composable
internal fun ExpandedTitle(
    parts: HeaderParts,
    header: ProfileHeader,
    collapsing: Boolean,
    onOpenPhoto: ((photoId: Long) -> Unit)?,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        parts.picture(header, collapsing, onOpenPhoto)
        Spacer(Modifier.size(MaterialTheme.spacing.medium))
        parts.name(header)
    }
}
