package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import dev.kyralabs.pingogram.core.ui.text.numericContent
import dev.kyralabs.pingogram.core.ui.theme.experimentalTypography
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.AboutBadge
import dev.kyralabs.pingogram.feature.settings.ui.settingsRowContainerColor
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The page's header in the look of About's: the badge, with a check while up to date, "Pingogram" over the version or
 * what is known, and a pill with the update's size and date, how much is there of it, or when the last check was. One
 * heading for screen readers, which hear it when it [isAnnounced].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateHero(
    state: UpdateUiState,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val content = state.content
    val isReady = (content as? UpdateContent.Found)?.step is UpdateStep.Ready
    val isAnnounced = isAnnounced(content)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = settingsRowContainerColor(),
    ) {
        Column(
            modifier = Modifier.padding(spacing.extraLarge),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            if (content == UpdateContent.UpToDate) {
                AboutBadge(UiR.drawable.ic_check, MaterialShapes.Cookie12Sided)
            } else {
                AboutBadge()
            }
            Column(
                modifier =
                    Modifier.semantics(mergeDescendants = true) {
                        heading()
                        if (isAnnounced) liveRegion = LiveRegionMode.Polite
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
            ) {
                Text(
                    stringResource(R.string.settings_about_app_name),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = heroTitle(state),
                    color = colors.primary,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.experimentalTypography.displaySmallWide,
                )
                heroPill(state)?.let { pill ->
                    HeroPill(pill, if (isReady) stringResource(R.string.settings_update_ready) else null)
                }
            }
        }
    }
}

/**
 * Whether screen readers hear the header by itself, politely: what a check found, and that the update can be installed.
 * They don't while it downloads, nor once a cancelled download is back at the version they heard before.
 */
@Composable
private fun isAnnounced(content: UpdateContent): Boolean {
    val step = (content as? UpdateContent.Found)?.step
    val isDownloading = step is UpdateStep.Downloading || step is UpdateStep.Waiting
    var hasDownloaded by remember { mutableStateOf(false) }
    LaunchedEffect(isDownloading) { if (isDownloading) hasDownloaded = true }
    return when (step) {
        null -> content == UpdateContent.UpToDate
        UpdateStep.Available -> !hasDownloaded
        else -> step is UpdateStep.Ready
    }
}

/** [text] on a tonal pill as About's version; [spoken] instead of it for screen readers. */
@Composable
private fun HeroPill(
    text: String,
    spoken: String?,
) {
    Text(
        text = text,
        modifier =
            Modifier
                .padding(top = MaterialTheme.spacing.extraSmall)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.extraSmall)
                .semantics { if (spoken != null) contentDescription = spoken },
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelMedium.numericContent,
    )
}

@Composable
private fun heroTitle(state: UpdateUiState): String =
    when (val content = state.content) {
        UpdateContent.Checking -> stringResource(R.string.settings_update_checking)
        UpdateContent.UpToDate -> stringResource(R.string.settings_update_up_to_date)
        is UpdateContent.CheckFailed -> state.installedVersion
        is UpdateContent.Found -> content.update.versionName
    }

@Composable
private fun heroPill(state: UpdateUiState): String? {
    val content = state.content as? UpdateContent.Found ?: return checkedPill(state)
    return when (val step = content.step) {
        UpdateStep.NotAllowed, is UpdateStep.Ready, UpdateStep.Installing -> {
            stringResource(R.string.settings_update_downloaded)
        }

        is UpdateStep.Failed -> {
            when {
                step.problem == UpdateProblem.NotInstalled -> stringResource(R.string.settings_update_downloaded)
                step.bytes > 0 -> megabytesOf(step.bytes, content.update.file.size)
                else -> sizeAndDate(content.update)
            }
        }

        UpdateStep.Available, is UpdateStep.Downloading, is UpdateStep.Waiting -> {
            sizeAndDate(content.update)
        }
    }
}

/** "Version 2.10.0 · Checked today, 9:41 AM"; without the version where the title says it already. */
@Composable
private fun checkedPill(state: UpdateUiState): String? {
    val checked = state.lastChecked?.let { stringResource(it.label(), it.text) }
    if (state.content is UpdateContent.CheckFailed) return checked
    val version = stringResource(R.string.settings_about_version, state.installedVersion)
    return if (checked == null) version else stringResource(R.string.settings_update_parts, version, checked)
}

private fun LastChecked.label(): Int =
    if (isToday) R.string.settings_update_checked_today else R.string.settings_update_checked
