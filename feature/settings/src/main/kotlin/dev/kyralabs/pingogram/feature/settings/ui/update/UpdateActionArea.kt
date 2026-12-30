package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import dev.kyralabs.pingogram.core.ui.component.isCompactWindow
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.text.numericContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The area at the bottom of the Update page, on `surfaceContainerHigh` over what scrolls: the one action that counts
 * now as a medium button, or the running download with its progress and "Cancel". One takes the other's place on the
 * motion scheme's springs. [onAllowInstalls] opens Android's page that lets Pingogram install apps.
 */
@Composable
internal fun UpdateActionArea(
    content: UpdateContent,
    onEvent: (UpdateEvent) -> Unit,
    onAllowInstalls: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        AnimatedContent(
            targetState = content,
            modifier =
                Modifier
                    .windowInsetsPadding(ScaffoldDefaults.contentWindowInsets.only(HorizontalAndBottom))
                    .wrapContentWidth()
                    .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = windowMargin(), vertical = MaterialTheme.spacing.large),
            transitionSpec = {
                fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) using
                    SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
            },
            contentAlignment = Alignment.Center,
            // Another number of bytes is no other content.
            contentKey = UpdateContent::actionKey,
            label = "updateAction",
        ) { shown ->
            UpdateAction(shown, onEvent, onAllowInstalls)
        }
    }
}

private val HorizontalAndBottom = WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom

/** What [UpdateAction] looks like for this content; a new one swaps it. */
private fun UpdateContent.actionKey(): Any =
    when (this) {
        UpdateContent.Checking, UpdateContent.UpToDate -> {
            UpdateEvent.Check
        }

        is UpdateContent.CheckFailed -> {
            UpdateContent.CheckFailed::class
        }

        is UpdateContent.Found -> {
            when (step) {
                is UpdateStep.Downloading, is UpdateStep.Waiting -> UpdateStep.Downloading::class
                is UpdateStep.Failed -> step.problem
                else -> step::class
            }
        }
    }

@Composable
private fun UpdateAction(
    content: UpdateContent,
    onEvent: (UpdateEvent) -> Unit,
    onAllowInstalls: () -> Unit,
) {
    when (content) {
        UpdateContent.Checking, UpdateContent.UpToDate -> {
            ActionButton(
                label = R.string.settings_update_check_now,
                onClick = { onEvent(UpdateEvent.Check) },
                isTonal = true,
                enabled = content == UpdateContent.UpToDate,
            )
        }

        is UpdateContent.CheckFailed -> {
            ActionButton(R.string.settings_update_try_again, onClick = { onEvent(UpdateEvent.Check) })
        }

        is UpdateContent.Found -> {
            FoundAction(content, onEvent, onAllowInstalls)
        }
    }
}

@Composable
private fun FoundAction(
    found: UpdateContent.Found,
    onEvent: (UpdateEvent) -> Unit,
    onAllowInstalls: () -> Unit,
) {
    val size = found.update.file.size
    when (val step = found.step) {
        UpdateStep.Available -> {
            ActionButton(R.string.settings_update_download, onClick = { onEvent(UpdateEvent.Download) })
        }

        is UpdateStep.Downloading -> {
            DownloadProgress(step.bytes, size, isWaiting = false, onCancel = { onEvent(UpdateEvent.CancelDownload) })
        }

        is UpdateStep.Waiting -> {
            DownloadProgress(step.bytes, size, isWaiting = true, onCancel = { onEvent(UpdateEvent.CancelDownload) })
        }

        UpdateStep.NotAllowed -> {
            ActionButton(R.string.settings_update_allow_button, onClick = onAllowInstalls)
        }

        is UpdateStep.Ready -> {
            ActionButton(
                label = R.string.settings_update_install,
                onClick = { onEvent(UpdateEvent.Install) },
                note = if (step.isInCall) R.string.settings_update_in_call else R.string.settings_update_install_note,
                enabled = !step.isInCall,
            )
        }

        UpdateStep.Installing -> {
            Installing()
        }

        is UpdateStep.Failed -> {
            if (step.problem == UpdateProblem.NotInstalled) {
                ActionButton(
                    R.string.settings_update_open_installer,
                    onClick = { onEvent(UpdateEvent.OpenInstaller) },
                )
            } else {
                ActionButton(R.string.settings_update_try_again, onClick = { onEvent(UpdateEvent.Download) })
            }
        }
    }
}

/** A medium button, as wide as the page on phones, under a [note] of what it does or why it is off. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActionButton(
    @StringRes label: Int,
    onClick: () -> Unit,
    @StringRes note: Int? = null,
    isTonal: Boolean = false,
    enabled: Boolean = true,
) {
    val height = ButtonDefaults.MediumContainerHeight
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        if (note != null) {
            Text(
                text = stringResource(note),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Button(
            onClick = onClick,
            shapes = ButtonDefaults.shapesFor(height),
            modifier = (if (isCompactWindow()) Modifier.fillMaxWidth() else Modifier).heightIn(min = height),
            enabled = enabled,
            colors = if (isTonal) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
        ) {
            Text(stringResource(label), textAlign = TextAlign.Center, style = ButtonDefaults.textStyleFor(height))
        }
    }
}

/** The running download: its progress, how much is there, and "Cancel"; flat while it waits for a connection. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadProgress(
    bytes: Long,
    size: Long,
    isWaiting: Boolean,
    onCancel: () -> Unit,
) {
    val downloaded = if (size > 0) bytes.toFloat() / size else 0f
    // It arrives about once a second: the bar glides from one value to the next.
    val progress by animateFloatAsState(
        targetValue = downloaded,
        animationSpec = WavyProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "updateProgress",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier =
                Modifier.weight(1f).semantics(mergeDescendants = true) {
                    progressBarRangeInfo = ProgressBarRangeInfo(downloaded, 0f..1f)
                },
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            LinearWavyProgressIndicator(
                progress = { progress },
                // TalkBack reads it with the text below, not as a bar of its own.
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                amplitude = if (isWaiting) NoAmplitude else WavyProgressIndicatorDefaults.indicatorAmplitude,
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val label = if (isWaiting) R.string.settings_update_waiting else R.string.settings_update_downloading
                Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = megabytesOf(bytes, size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.numericContent,
                )
            }
        }
        FilledTonalIconButton(onClick = onCancel, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(UiR.drawable.ic_close), stringResource(R.string.settings_update_cancel))
        }
    }
}

private val NoAmplitude: (Float) -> Float = { 0f }

/** Android copies the file, which takes a few seconds; then it closes the app. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Installing() {
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(R.string.settings_update_installing), style = MaterialTheme.typography.bodyMedium)
    }
}
