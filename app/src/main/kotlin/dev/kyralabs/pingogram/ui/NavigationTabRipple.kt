package dev.kyralabs.pingogram.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/**
 * How far the ripple of a floating navigation bar tab reaches: from the middle of the tab as it is pressed
 * ([restingWidth]) to the far corner of its pill once selected ([selectedWidth], [pillHeight]).
 *
 * Android sets a ripple's radius as the press starts and keeps it, while the tab grows as it is selected (its icon and,
 * on narrow phones, its name come in). A radius taken from the tab under the finger, as Compose does by itself, ended
 * short of the pill's ends, with the circle's edge showing. Half the selected pill would do only where the circle stays
 * in the middle of the growing tab: since Android 12 its middle stays where it was at the press too.
 *
 * The same whether the tab is selected or not: another radius makes another ripple, and the one that runs would end.
 */
internal fun navigationTabRippleRadius(
    restingWidth: Dp,
    selectedWidth: Dp,
    pillHeight: Dp,
): Dp = hypot((selectedWidth - restingWidth / 2).value, (pillHeight / 2).value).dp
