package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.component.pageTitleStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing

// Every settings page's shared look (docs/DESIGN_SYSTEM.md §13.10): the top bar's height, the groups' spacing and
// the text fields' colors.

/**
 * The bar's expanded height (`docs/DESIGN_SYSTEM.md` §13.10): the collapsed row, the room that sets the title as low as
 * Android's Settings sets its own, one line of the expanded title ([pageTitleStyle]) and the room below it, in the
 * current font scale.
 */
@Composable
internal fun settingsTopBarExpandedHeight(): Dp {
    val line =
        with(LocalDensity.current) {
            pageTitleStyle(expanded = true).lineHeight.toDp()
        }
    val spacing = MaterialTheme.spacing
    return TopAppBarDefaults.MediumAppBarCollapsedHeight + spacing.extraExtraLarge + spacing.small + line +
        spacing.medium
}

/**
 * How far in from the bar's edge its back button and actions sit, so they start and end on the window margin
 * (`docs/DESIGN_SYSTEM.md` §13.10, "Top bar"): the compact margin, less the `spacing.extraSmall` Material's top app bar
 * keeps its slots from its edges (the bar itself moves in with wider windows' margins).
 */
@Composable
@ReadOnlyComposable
internal fun barEdgeInset(): Dp = MaterialTheme.spacing.windowMarginCompact - MaterialTheme.spacing.extraSmall

/**
 * How far apart a page's groups sit: `spacing.large` (`docs/DESIGN_SYSTEM.md` §13.10).
 */
@Composable
@ReadOnlyComposable
internal fun settingsGroupSpacing(): Dp = MaterialTheme.spacing.large

/** The filled text fields: their container a settings row's, in every state. */
@Composable
internal fun settingsFieldColors(): TextFieldColors =
    settingsRowContainerColor().let { container ->
        TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container,
            errorContainerColor = container,
        )
    }
