package dev.kyralabs.pingogram.feature.settings.ui.transcription

import androidx.annotation.StringRes
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsIconTone
import dev.kyralabs.pingogram.feature.settings.ui.SettingsItemIcon
import dev.kyralabs.pingogram.feature.settings.ui.SettingsRow
import dev.kyralabs.pingogram.feature.settings.ui.settingsRowColors
import java.text.NumberFormat
import java.util.Locale
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A speech [language]'s row, by its name in [locale]: where it stands, and what a tap does ([onDownload]) where it is
 * not on the device. A download that waits or failed says so where the device [isOffline]. Screen readers hear each
 * change; of the percentages, only the first, with which the download begins.
 */
@Composable
internal fun LanguageRow(
    language: TranscriptionLanguage,
    isOffline: Boolean,
    locale: Locale,
    shapes: ListItemShapes,
    onDownload: () -> Unit,
) {
    val state = language.state
    val lacksConnection = isOffline && (state == LanguageState.Waiting || state == LanguageState.Failed)
    val action = state.actionLabel(lacksConnection)?.let { stringResource(it) }
    val firstPercentage = remember(state is LanguageState.Downloading) { state }
    // A row stays one that is tapped once its language is there, or a screen reader would lose its place on it.
    val isTapped = remember { state != LanguageState.Ready }
    SettingsRow(
        title = Locale.forLanguageTag(language.tag).getDisplayName(locale),
        shapes = shapes,
        // Names what a tap does; the row's click supplies the action.
        modifier = if (action == null) Modifier else Modifier.semantics { onClick(label = action, action = null) },
        leading = { SettingsItemIcon(state.icon(), state.iconTone()) },
        supportingContent = {
            Text(
                text =
                    if (lacksConnection) {
                        stringResource(R.string.settings_transcription_language_offline)
                    } else {
                        state.label(locale)
                    },
                modifier =
                    Modifier.semantics {
                        if (state !is LanguageState.Downloading || state == firstPercentage) {
                            liveRegion = LiveRegionMode.Polite
                        }
                    },
            )
        },
        onClick = if (isTapped) onDownload else null,
        enabled = !isTapped || action != null,
        colors = undimmedRowColors(),
    )
}

/** The row's colors, the same while a tap does nothing: what Android is doing stays easy to read. */
@Composable
private fun undimmedRowColors(): ListItemColors =
    settingsRowColors().let {
        it.copy(
            disabledContainerColor = it.containerColor,
            disabledContentColor = it.contentColor,
            disabledSupportingContentColor = it.supportingContentColor,
        )
    }

private fun LanguageState.icon(): Int =
    when (this) {
        LanguageState.Ready -> {
            UiR.drawable.ic_check_circle_filled
        }

        LanguageState.NotDownloaded -> {
            UiR.drawable.ic_download
        }

        LanguageState.Failed -> {
            UiR.drawable.ic_error
        }

        LanguageState.Asking, LanguageState.Requested, LanguageState.Waiting, is LanguageState.Downloading -> {
            UiR.drawable.ic_schedule
        }
    }

private fun LanguageState.iconTone(): SettingsIconTone =
    if (this == LanguageState.Failed) SettingsIconTone.Error else SettingsIconTone.Default

@Composable
private fun LanguageState.label(locale: Locale): String =
    when (this) {
        LanguageState.Ready -> {
            stringResource(R.string.settings_transcription_language_ready)
        }

        LanguageState.NotDownloaded -> {
            stringResource(R.string.settings_transcription_language_not_downloaded)
        }

        LanguageState.Asking -> {
            stringResource(R.string.settings_transcription_language_asking)
        }

        LanguageState.Requested -> {
            stringResource(R.string.settings_transcription_language_requested)
        }

        LanguageState.Waiting -> {
            stringResource(R.string.settings_transcription_language_waiting)
        }

        is LanguageState.Downloading -> {
            val format = remember(locale) { NumberFormat.getPercentInstance(locale) }
            stringResource(
                R.string.settings_transcription_language_downloading_percent,
                format.format(percent / WHOLE),
            )
        }

        LanguageState.Failed -> {
            stringResource(R.string.settings_transcription_language_failed)
        }
    }

/** What a tap on the row does, or null where it does nothing. */
@StringRes
private fun LanguageState.actionLabel(lacksConnection: Boolean): Int? =
    when (this) {
        LanguageState.Waiting -> {
            if (lacksConnection) R.string.settings_retry else R.string.settings_transcription_language_check
        }

        LanguageState.NotDownloaded -> {
            R.string.settings_transcription_language_download
        }

        LanguageState.Requested, LanguageState.Failed -> {
            R.string.settings_retry
        }

        LanguageState.Ready, LanguageState.Asking, is LanguageState.Downloading -> {
            null
        }
    }

private const val WHOLE = 100.0
