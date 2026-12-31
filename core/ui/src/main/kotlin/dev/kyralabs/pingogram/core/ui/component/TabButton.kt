package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.haptics.performChoice

// The tabs made of a button group in a horizontal scroll (docs/DESIGN_SYSTEM.md §6 "Folder tabs"), where every button
// is only as wide as its content and padding, so what a press takes from its neighbours has to come from the padding.

/**
 * A tab in a scrolling button group: a [ToggleButton] whose [content] keeps its full width while a press beside it
 * takes some of the button's ([growWhenPressed]). The padding gives way instead, where Material's own button keeps its
 * padding and cuts or wraps the content. At rest it looks the same as Material's. A tap on another tab gives a light
 * tick ([performChoice]), one on the tab that shows nothing.
 */
@Composable
fun TabButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shapes: ToggleButtonShapes,
    colors: ToggleButtonColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val haptics = LocalAppHaptics.current
    ToggleButton(
        checked = checked,
        onCheckedChange = {
            haptics.performChoice(isChosen = checked)
            onCheckedChange(it)
        },
        modifier = modifier,
        enabled = enabled,
        shapes = shapes,
        colors = colors,
        contentPadding = TabHeightPadding,
        interactionSource = interactionSource,
    ) {
        Row(Modifier.paddingThatGives(), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/**
 * A tab's [icon] with a [badge] over its top end, for a [TabButton] that shows its icon alone. Material's `BadgedBox`
 * gives a badge at most the icon's width, where a count of two or three digits wraps; here it is as wide as it needs
 * to be. Where it reaches further past the icon than a one-digit count's, or higher than the tab's padding at a large
 * font size, the tab gets larger, so its edge never cuts it either. A one-digit count looks as in a `BadgedBox`.
 */
@Composable
fun BadgedTabIcon(
    badge: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    Layout(contents = listOf({ Box { icon() } }, { Box { badge() } }), modifier = modifier) { (icons, badges), limits ->
        val iconPlaceable = icons.single().measure(limits.copy(minWidth = 0, minHeight = 0))
        val badgePlaceable = badges.single().measure(Constraints())
        val badgeStart = iconPlaceable.width - BadgeOverlapWidth.roundToPx()
        val past = badgeStart + badgePlaceable.width - iconPlaceable.width - PastIcon.roundToPx()
        val badgeAbove = badgePlaceable.height - BadgeOverlapHeight.roundToPx()
        // Above and below, so the icon stays in line with the other tabs'.
        val room = (badgeAbove - TabHeightPadding.calculateTopPadding().roundToPx()).coerceAtLeast(0)
        layout(iconPlaceable.width + past.coerceAtLeast(0), iconPlaceable.height + 2 * room) {
            iconPlaceable.placeRelative(0, room)
            badgePlaceable.placeRelative(badgeStart, room - badgeAbove)
        }
    }
}

/**
 * Material's press physics (`animateWidth`) for a [TabButton] in [scope]: pressed, it grows and takes the room from its
 * neighbours, from each at most [MaxTaken]. Material's own limit is more than a tab's padding.
 */
fun Modifier.growWhenPressed(
    scope: ButtonGroupScope,
    interactionSource: InteractionSource,
): Modifier = with(scope) { this@growWhenPressed.animateWidth(interactionSource, compressionLimit = MaxTaken) }

/** The content at its full width, centred between the tab's side paddings, or what is left of them. */
private fun Modifier.paddingThatGives(): Modifier =
    layout { measurable, constraints ->
        val content = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val width = constraints.constrainWidth(content.width + 2 * SidePadding.roundToPx())
        layout(width, content.height) { content.place((width - content.width) / 2, 0) }
    }

private val TabPadding = ToggleButtonDefaults.contentPaddingFor(ToggleButtonDefaults.MinHeight)

private val TabHeightPadding =
    PaddingValues(top = TabPadding.calculateTopPadding(), bottom = TabPadding.calculateBottomPadding())

/** The same at both sides. */
private val SidePadding = TabPadding.calculateStartPadding(LayoutDirection.Ltr)

/**
 * The most a tab gives to one pressed neighbour: half a side's padding. With both neighbours pressed and their springs
 * at the top of their swing, that still leaves a third of its padding.
 */
private val MaxTaken = SidePadding / 2

/** How far Material's `BadgedBox` puts a badge with a count over its icon. */
private val BadgeOverlapWidth = 12.dp
private val BadgeOverlapHeight = 14.dp

/** How far a badge may reach into the tab's padding: more than a one-digit count's, and what a squeezed tab keeps. */
private val PastIcon = 6.dp
