package dev.kyralabs.pingogram.feature.settings.ui.privacyscreen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.PrivacyScreenViewModel
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroup
import dev.kyralabs.pingogram.feature.settings.ui.SettingsHeroSwitch
import dev.kyralabs.pingogram.feature.settings.ui.SettingsInfoFooter
import dev.kyralabs.pingogram.feature.settings.ui.SettingsPageScaffold
import dev.kyralabs.pingogram.feature.settings.ui.SettingsSegment
import dev.kyralabs.pingogram.feature.settings.ui.SwitchErrors

/** The Privacy screen page: hoists [PrivacyScreenViewModel] and shows in snackbars what could not be saved. */
@Composable
internal fun PrivacyScreenRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PrivacyScreenViewModel = hiltViewModel(),
) {
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val still by viewModel.still.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    SwitchErrors(snackbarHostState, viewModel.errors)
    PrivacyScreenPage(enabled, viewModel::onCheckedChange, onBack, modifier, still, snackbarHostState)
}

/**
 * Settings → Privacy and security → Privacy screen (`REQUIREMENTS.md` FR-X25, owner decision 2026-12-28): "Use
 * privacy screen" as the page's master switch, two sample messages that are covered while it is on
 * ([PrivacyScreenSamples]), and what it is for in the info footer. [enabled] is null until the setting is read.
 */
@Composable
internal fun PrivacyScreenPage(
    enabled: Boolean?,
    onEnabledChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    still: Boolean = false,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    SettingsPageScaffold(
        title = stringResource(R.string.settings_privacy_screen),
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) {
        if (enabled == null) {
            val loading = stringResource(R.string.settings_appearance_loading)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                DelayedLoadingIndicator(Modifier.semantics { contentDescription = loading })
            }
        } else {
            SettingsHeroSwitch(
                title = stringResource(R.string.settings_privacy_screen_use),
                checked = enabled,
                onCheckedChange = onEnabledChange,
            )
            SettingsGroup {
                item { shapes ->
                    SettingsSegment(shapes) {
                        PrivacyScreenSamples(enabled, Modifier.padding(MaterialTheme.spacing.large), still)
                    }
                }
            }
            SettingsInfoFooter(stringResource(R.string.settings_privacy_screen_info))
        }
    }
}

@PingogramPreviews
@Composable
private fun PrivacyScreenPageOnPreview() {
    PingogramPreview { PrivacyScreenPage(enabled = true, onEnabledChange = {}, onBack = {}) }
}

@PingogramPreviews
@Composable
private fun PrivacyScreenPageOffPreview() {
    PingogramPreview { PrivacyScreenPage(enabled = false, onEnabledChange = {}, onBack = {}) }
}

@PingogramPreviews
@Composable
private fun PrivacyScreenPageLoadingPreview() {
    PingogramPreview { PrivacyScreenPage(enabled = null, onEnabledChange = {}, onBack = {}) }
}
