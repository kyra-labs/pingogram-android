package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import dev.kyralabs.pingogram.core.ui.component.TabScroll
import dev.kyralabs.pingogram.core.ui.component.growWhenPressed

// The folder tabs' colors, chip shapes and place in their group (FolderTabs, docs/DESIGN_SYSTEM.md §13.3).

/**
 * The tabs' colors in the floating bar, as the floating navigation bar's tabs (`docs/DESIGN_SYSTEM.md` §13.3): the
 * chips at rest without a container, their labels in `onSurfaceVariant` on the bar's `surfaceContainerHigh`, the
 * selected chip a tinted pill, `secondaryContainer` / `onSecondaryContainer`.
 */
@Composable
internal fun folderButtonColors(): ToggleButtonColors {
    val scheme = MaterialTheme.colorScheme
    return ToggleButtonDefaults.colors(
        containerColor = Color.Transparent,
        contentColor = scheme.onSurfaceVariant,
        checkedContainerColor = scheme.secondaryContainer,
        checkedContentColor = scheme.onSecondaryContainer,
    )
}

/**
 * The folder chips (`docs/DESIGN_SYSTEM.md` §13.3): apart rather than connected, at rest with the shape scale's
 * `small` corners, which shape the pressed state of a chip without a container, the selected one a full pill, morphing
 * on press.
 */
@Composable
internal fun chipShapes(): ToggleButtonShapes =
    ToggleButtonShapes(
        shape = MaterialTheme.shapes.small,
        pressedShape = MaterialTheme.shapes.extraSmall,
        checkedShape = CircleShape,
    )

/**
 * What the chip of tab [index] is in the tabs' group: its press physics, its place for the [scroll] and its menu. One
 * instance while the [tab] is the same, so the tab skips when another one's count changes: Material's `animateWidth`
 * alone never equals the one before.
 */
@Composable
internal fun ButtonGroupScope.rememberInGroup(
    tab: FolderTab,
    index: Int,
    interactionSource: InteractionSource,
    scroll: TabScroll,
    tabMenu: TabMenu,
): Modifier =
    remember(tab, index, interactionSource, scroll, tabMenu, MaterialTheme.motionScheme) {
        Modifier
            .growWhenPressed(this, interactionSource)
            .onPlaced { scroll.buttonBounds[index] = it.boundsInParent() }
            .tabMenu(tabMenu, tab, index)
    }
