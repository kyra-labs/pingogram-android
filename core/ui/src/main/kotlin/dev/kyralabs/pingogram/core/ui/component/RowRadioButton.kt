package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import dev.kyralabs.pingogram.core.ui.theme.isRaisedContrast

/**
 * Material's [RadioButton] of a row that takes the click itself and shows a container of its own while [selected], in
 * the [chosenRowAccent].
 */
@Composable
fun RowRadioButton(
    selected: Boolean,
    enabled: Boolean = true,
) {
    RadioButton(
        selected = selected,
        onClick = null,
        enabled = enabled,
        colors = RadioButtonDefaults.colors(selectedColor = chosenRowAccent()),
    )
}

/**
 * The color of a control on a chosen row's container (`docs/DESIGN_SYSTEM.md` §2.2, "Chosen row's accent"): `primary`,
 * and with medium or high contrast the row's content color, as `primary` falls under 3:1 on the container roles there.
 */
@Composable
@ReadOnlyComposable
fun chosenRowAccent(): Color = if (isRaisedContrast()) LocalContentColor.current else MaterialTheme.colorScheme.primary
