package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * About's "Community" group, right below its header (`docs/DESIGN_SYSTEM.md` §13.10, About): "Contributors", and
 * "Support Pingogram" only where [showsSupport] says the build has it ([AboutUiState.showsSupport]).
 */
@Composable
internal fun AboutCommunity(
    showsSupport: Boolean,
    onEvent: (AboutEvent) -> Unit,
) {
    SettingsGroup(title = stringResource(R.string.settings_about_section_community)) {
        contributorsItem(onClick = { onEvent(AboutEvent.OpenContributors) })
        if (showsSupport) supportItem(onClick = { onEvent(AboutEvent.OpenSupport) })
    }
}

/** "Contributors", which opens the page that thanks those who build and translate Pingogram ([onClick]). */
private fun SettingsGroupScope.contributorsItem(onClick: () -> Unit) =
    item { shapes ->
        SettingsRow(
            title = stringResource(R.string.settings_contributors_title),
            shapes = shapes,
            supportingContent = { Text(stringResource(R.string.settings_about_contributors_summary)) },
            onClick = onClick,
        )
    }

/** "Support Pingogram", which opens where a donation to its developer goes in the browser ([onClick]). */
private fun SettingsGroupScope.supportItem(onClick: () -> Unit) =
    item { shapes ->
        SettingsRow(
            title = stringResource(R.string.settings_about_support),
            shapes = shapes,
            supportingContent = { Text(stringResource(R.string.settings_about_support_summary)) },
            trailingContent = {
                // Says that the row leaves the app; the row's text names it.
                Icon(painter = painterResource(UiR.drawable.ic_open_in_new), contentDescription = null)
            },
            onClick = onClick,
        )
    }
