package dev.kyralabs.pingogram.feature.settings.ui.folders

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsListRowStyle
import dev.kyralabs.pingogram.feature.settings.ui.SettingsRow
import dev.kyralabs.pingogram.feature.settings.ui.foldertabs.labelRes
import dev.kyralabs.pingogram.feature.settings.ui.settingsListRow

/** What the Chat folders page's "Folder tabs" row shows and does: the chosen [style], and opening the tabs' page. */
internal class FolderTabsEntry(
    val style: FolderTabStyle,
    val onOpen: () -> Unit,
)

/**
 * "Folder tabs" (owner decision 2026-12-28): one row that opens the folder tabs' own page, with what the tabs show
 * ("Names", "Icons and names" or "Icons") as its summary.
 */
internal fun LazyListScope.folderTabsRow(
    entry: FolderTabsEntry,
    style: SettingsListRowStyle,
) {
    item(key = FOLDER_TABS, contentType = FOLDER_TABS) {
        SettingsRow(
            title = stringResource(R.string.settings_folder_tabs),
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            supportingContent = { Text(stringResource(entry.style.labelRes())) },
            onClick = entry.onOpen,
            // The room a section header would keep above the row, which follows the folders' footer.
            modifier = Modifier.settingsListRow(this, style).padding(top = MaterialTheme.spacing.large),
        )
    }
}

private const val FOLDER_TABS = "folderTabs"
