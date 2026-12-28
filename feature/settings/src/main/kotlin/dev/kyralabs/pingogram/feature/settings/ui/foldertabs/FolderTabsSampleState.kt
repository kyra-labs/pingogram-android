package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** A folder of the user's as the drawing names it: its [title] and TDLib's name of its icon. */
@Immutable
data class SampleFolder(
    val title: String,
    val iconName: String?,
)

/**
 * What [FolderTabsSample] draws: what each tab shows ([style]), whether "Edit folders" ends the bar ([editButton]),
 * whether the bar sits above the navigation bar ([atBottom]), whether the tabs carry counts ([counters]), and the
 * user's first [folders]; without any, bars stand in for two. While [still] (power saving holds stickers still) a
 * change shows at once.
 */
@Immutable
data class FolderTabsSampleState(
    val style: FolderTabStyle = FolderTabStyle.Text,
    val editButton: Boolean = true,
    val atBottom: Boolean = false,
    val counters: Boolean = true,
    val folders: ImmutableList<SampleFolder> = persistentListOf(),
    val still: Boolean = false,
) {
    val showsNames: Boolean get() = style != FolderTabStyle.Icon
    val showsIcons: Boolean get() = style != FolderTabStyle.Text
}
