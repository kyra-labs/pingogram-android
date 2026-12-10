package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.theme.experimentalTypography
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.R as UiR

// Every settings page's shared look (docs/DESIGN_SYSTEM.md §13.10): the top bar's height, the groups' spacing and
// category colors, and the chevrons of rows that open a page.

/**
 * The bar's expanded height (`docs/DESIGN_SYSTEM.md` §13.10): the collapsed row, the room that sets the title as low as
 * Android's Settings sets its own, one line of `displaySmallWide` and the room below it, in the current font scale.
 */
@Composable
internal fun settingsTopBarExpandedHeight(): Dp {
    val line =
        with(LocalDensity.current) {
            MaterialTheme.experimentalTypography.displaySmallWide.lineHeight
                .toDp()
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

/**
 * The chevron that ends a row opening another page (`docs/DESIGN_SYSTEM.md` §13.10): Material Symbols'
 * `chevron_right` in `onSurfaceVariant`, mirrored right to left by itself, decorative (the row's title names the page).
 */
@Composable
internal fun PageChevron() {
    Icon(
        painter = painterResource(UiR.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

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
