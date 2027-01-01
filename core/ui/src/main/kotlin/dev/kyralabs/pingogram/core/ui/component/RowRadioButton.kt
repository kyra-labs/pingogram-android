package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import dev.kyralabs.pingogram.core.ui.theme.isLightHighContrast

/**
 * Material's [RadioButton] of a row that takes the click itself and shows a container of its own while [selected]
 * (`docs/DESIGN_SYSTEM.md` §2.2, "Chosen row's radio button"). In light high contrast it takes the row's content color:
 * `primary`, Material's, is as dark there as the container.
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
        colors =
            if (isLightHighContrast()) {
                RadioButtonDefaults.colors(selectedColor = LocalContentColor.current)
            } else {
                RadioButtonDefaults.colors()
            },
    )
}
