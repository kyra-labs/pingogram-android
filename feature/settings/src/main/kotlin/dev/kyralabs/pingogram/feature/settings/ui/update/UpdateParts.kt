package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNoteKind
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNotes
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsFooter
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroup
import dev.kyralabs.pingogram.feature.settings.ui.SettingsMessageCard
import dev.kyralabs.pingogram.feature.settings.ui.SettingsRow
import dev.kyralabs.pingogram.feature.settings.ui.SettingsSectionHeader
import dev.kyralabs.pingogram.feature.settings.ui.SettingsSegment
import dev.kyralabs.pingogram.feature.settings.ui.SwitchItem
import kotlinx.collections.immutable.ImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

/** What went wrong, or what Android wants to know first, as a card below the header; nothing in any other state. */
@Composable
internal fun UpdateMessage(content: UpdateContent) {
    if (content is UpdateContent.CheckFailed) CheckFailedCard(content.isConnectionLost)
    if (content !is UpdateContent.Found) return
    val step = content.step
    if (step is UpdateStep.Failed) ProblemCard(step, content.update.file.size)
    if (step == UpdateStep.NotAllowed) {
        SettingsMessageCard(
            icon = UiR.drawable.ic_lock_open,
            title = stringResource(R.string.settings_update_allow_title),
            summary = stringResource(R.string.settings_update_allow_text),
            isAnnounced = true,
        )
    }
}

@Composable
private fun CheckFailedCard(isConnectionLost: Boolean) =
    if (isConnectionLost) {
        SettingsMessageCard(
            icon = UiR.drawable.ic_wifi_off,
            title = stringResource(R.string.settings_update_no_connection),
            summary = stringResource(R.string.settings_update_no_connection_check),
            isError = true,
        )
    } else {
        SettingsMessageCard(
            icon = UiR.drawable.ic_error,
            title = stringResource(R.string.settings_update_check_failed),
            summary = stringResource(R.string.settings_update_check_failed_text),
            isError = true,
        )
    }

@Composable
private fun ProblemCard(
    failed: UpdateStep.Failed,
    size: Long,
) = when (failed.problem) {
    UpdateProblem.NoConnection -> {
        SettingsMessageCard(
            icon = UiR.drawable.ic_wifi_off,
            title = stringResource(R.string.settings_update_no_connection),
            summary = stringResource(R.string.settings_update_no_connection_download),
            isError = true,
        )
    }

    UpdateProblem.NoRoom -> {
        SettingsMessageCard(
            icon = R.drawable.ic_storage,
            title = stringResource(R.string.settings_update_no_room),
            summary = stringResource(R.string.settings_update_no_room_text, megabytesNeeded(size, failed.bytes)),
            isError = true,
        )
    }

    UpdateProblem.NotGenuine -> {
        SettingsMessageCard(
            icon = UiR.drawable.ic_error,
            title = stringResource(R.string.settings_update_not_genuine),
            summary = stringResource(R.string.settings_update_not_genuine_text),
            isError = true,
        )
    }

    UpdateProblem.NotInstalled -> {
        SettingsMessageCard(
            icon = UiR.drawable.ic_error,
            title = stringResource(R.string.settings_update_not_installed),
            summary = stringResource(R.string.settings_update_not_installed_text),
            isError = true,
        )
    }
}

/** That the updater's own connection does not use the user's proxy; only shown while one is on. */
@Composable
internal fun UpdateProxyNote() = SettingsFooter(stringResource(R.string.settings_update_proxy_note))

/** What changed, in a group for each kind; English, as the release names it, and shown as plain text. */
@Composable
internal fun UpdateNotes(notes: ImmutableList<AppUpdateNotes>) {
    notes.forEach { group ->
        Column {
            NotesHeader(group.kind)
            SettingsGroup {
                group.items.forEach { note ->
                    item { shapes ->
                        SettingsSegment(shapes) {
                            Text(
                                text = note,
                                modifier =
                                    Modifier.fillMaxWidth().padding(
                                        horizontal = MaterialTheme.spacing.large,
                                        vertical = MaterialTheme.spacing.medium,
                                    ),
                                // English in every language, so from left to right.
                                style = MaterialTheme.typography.bodyMedium.userContent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesHeader(kind: AppUpdateNoteKind) {
    val (icon, title) =
        when (kind) {
            AppUpdateNoteKind.Added -> UiR.drawable.ic_auto_awesome to R.string.settings_update_new
            AppUpdateNoteKind.Changed -> UiR.drawable.ic_tune to R.string.settings_update_better
            AppUpdateNoteKind.Fixed -> UiR.drawable.ic_check_circle to R.string.settings_update_fixed
        }
    NotesHeader(icon, stringResource(title))
}

/** A group's header as every settings page's, after a decorative [icon]. */
@Composable
private fun NotesHeader(
    @DrawableRes icon: Int,
    title: String,
) {
    Row(
        modifier = Modifier.padding(start = MaterialTheme.spacing.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            // The header's own space below its text, so that their middles meet at every font size.
            modifier = Modifier.padding(bottom = MaterialTheme.spacing.small),
            tint = MaterialTheme.colorScheme.primary,
        )
        SettingsSectionHeader(title)
    }
}

/** The switch for the daily check, the installed version's release notes on GitHub, and what GitHub sees. */
@Composable
internal fun UpdateSettings(
    state: UpdateUiState,
    onEvent: (UpdateEvent) -> Unit,
) {
    SettingsGroup(footer = stringResource(R.string.settings_update_github_note)) {
        item { shapes ->
            SwitchItem(
                title = stringResource(R.string.settings_about_check_updates),
                summary = stringResource(R.string.settings_update_daily_summary),
                checked = state.checksDaily,
                shapes = shapes,
                onCheckedChange = { onEvent(UpdateEvent.SetChecksDaily(it)) },
            )
        }
        item { shapes ->
            SettingsRow(
                title = stringResource(R.string.settings_update_whats_new, state.installedVersion),
                shapes = shapes,
                trailingContent = {
                    // Says that the row leaves the app; the row's text names it.
                    Icon(painterResource(UiR.drawable.ic_open_in_new), contentDescription = null)
                },
                onClick = { onEvent(UpdateEvent.OpenReleaseNotes) },
            )
        }
    }
}
