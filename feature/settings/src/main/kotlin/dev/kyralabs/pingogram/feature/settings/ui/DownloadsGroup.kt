package dev.kyralabs.pingogram.feature.settings.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadsFolder
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * "Downloads": first, where the app can open it ([onOpenDownloads]), the Downloads page's row, the files on its list as
 * its summary ([counts], none until read), ending in the chevron (owner decision 2026-12-11, §6 "Downloads", so the
 * page is reachable once the Chats header's button has left); then "Save to Downloads folder", the folder as its
 * summary ("Download/Pingogram" until one is chosen, "Can't reach this folder" when it is gone), which opens the
 * system folder picker ([onPickFolder]); "Use Download/Pingogram" while a folder is chosen; and "Keep out of the
 * gallery", which applies to a chosen folder only and is disabled otherwise (`docs/DESIGN_SYSTEM.md` §13.10
 * "Dependent settings").
 */
@Composable
internal fun DownloadsGroup(
    folder: DownloadsFolder,
    onPickFolder: () -> Unit,
    onEvent: (DownloadsFolderEvent) -> Unit,
    counts: DownloadCounts? = null,
    onOpenDownloads: (() -> Unit)? = null,
) {
    val chosen = folder as? DownloadsFolder.Chosen
    SettingsGroup(title = stringResource(R.string.settings_section_downloads)) {
        if (onOpenDownloads != null) {
            item(key = PAGE) { shapes ->
                SettingsRow(
                    title = stringResource(R.string.settings_downloads_page),
                    shapes = shapes,
                    icon = UiR.drawable.ic_download,
                    supportingContent = counts?.let { { Text(countsSummary(it)) } },
                    trailingContent = {
                        Icon(
                            painterResource(UiR.drawable.ic_chevron_right),
                            contentDescription = null,
                        )
                    },
                    onClick = onOpenDownloads,
                )
            }
        }
        item(key = FOLDER) { shapes ->
            SettingsRow(
                title = stringResource(R.string.settings_downloads_folder),
                shapes = shapes,
                icon = UiR.drawable.ic_folder_filled,
                supportingContent = { Text(folderSummary(chosen)) },
                onClick = onPickFolder,
            )
        }
        if (chosen != null) {
            item(key = USE_DEFAULT) { shapes ->
                SettingsRow(
                    title = stringResource(R.string.settings_downloads_use_default),
                    shapes = shapes,
                    icon = UiR.drawable.ic_refresh,
                    onClick = { onEvent(DownloadsFolderEvent.UseDefault) },
                )
            }
        }
        item(key = GALLERY) { shapes ->
            SwitchItem(
                title = stringResource(R.string.settings_downloads_keep_out_of_gallery),
                summary =
                    stringResource(
                        if (chosen == null) {
                            R.string.settings_downloads_choose_folder_first
                        } else {
                            R.string.settings_downloads_keep_out_of_gallery_summary
                        },
                    ),
                checked = chosen?.keepsOutOfGallery == true,
                shapes = shapes,
                enabled = chosen?.isReachable == true,
                icon = UiR.drawable.ic_visibility_off_filled,
                onCheckedChange = { onEvent(DownloadsFolderEvent.SetKeepsOutOfGallery(it)) },
            )
        }
    }
}

/**
 * Opens the system folder picker; the folder picked becomes the one "Save to Downloads" uses ([onEvent]), and backing
 * out changes nothing. The repository keeps the folder's grant.
 */
@Composable
internal fun rememberDownloadsFolderPicker(onEvent: (DownloadsFolderEvent) -> Unit): () -> Unit {
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
            uri?.let { onEvent(DownloadsFolderEvent.Choose(it.toString())) }
        }
    return remember(launcher) { { launcher.launch(null) } }
}

/** "3 downloading · 14 downloaded", either part alone when the other has none, or that the list is empty. */
@Composable
private fun countsSummary(counts: DownloadCounts): String {
    val downloading =
        pluralStringResource(R.plurals.settings_downloads_downloading, counts.downloading, counts.downloading)
    val downloaded = pluralStringResource(R.plurals.settings_downloads_downloaded, counts.completed, counts.completed)
    return when {
        counts.downloading > 0 && counts.completed > 0 -> {
            stringResource(
                R.string.settings_downloads_counts,
                downloading,
                downloaded,
            )
        }

        counts.downloading > 0 -> {
            downloading
        }

        counts.completed > 0 -> {
            downloaded
        }

        else -> {
            stringResource(R.string.settings_downloads_none)
        }
    }
}

/** The folder files are saved into: its name, Download/Pingogram without one, or that it cannot be reached. */
@Composable
private fun folderSummary(chosen: DownloadsFolder.Chosen?): String =
    when {
        chosen == null -> stringResource(R.string.settings_downloads_default_folder)
        chosen.isReachable -> chosen.name
        else -> stringResource(R.string.settings_downloads_folder_unreachable)
    }

private const val PAGE = "page"
private const val FOLDER = "folder"
private const val USE_DEFAULT = "use_default"
private const val GALLERY = "gallery"
