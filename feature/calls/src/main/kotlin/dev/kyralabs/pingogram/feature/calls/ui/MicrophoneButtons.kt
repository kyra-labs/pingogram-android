package dev.kyralabs.pingogram.feature.calls.ui

import androidx.annotation.StringRes
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.component.ButtonPair
import dev.kyralabs.pingogram.core.ui.component.ButtonPairLabel
import dev.kyralabs.pingogram.feature.calls.R

/**
 * The buttons below why a call or a group call needs the microphone: [dismissLabel], then "Continue" to Android's
 * request or, once Android no longer asks ([canAsk] is false), "Open settings".
 */
@Composable
internal fun MicrophoneButtons(
    @StringRes dismissLabel: Int,
    canAsk: Boolean,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ButtonPair(
        secondary = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                ButtonPairLabel(stringResource(dismissLabel))
            }
        },
        primary = {
            Button(onClick = onContinue, shapes = ButtonDefaults.shapes()) {
                ButtonPairLabel(
                    text = stringResource(if (canAsk) R.string.call_continue else R.string.call_open_settings),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
        modifier = modifier,
    )
}
