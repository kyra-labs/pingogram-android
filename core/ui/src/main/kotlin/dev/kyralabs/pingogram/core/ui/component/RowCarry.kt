package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** The numbers of a carried row, from the preview the owner approved (2027-01-01). */
object RowCarryTokens {
    /** How far past the group's first or last place a row goes at most, and how soon it gets heavy. */
    val PullLimit = 46.dp
    val PullDistance = 110.dp
}

/** How the rows of a list are carried, for [rememberListReorderState]. */
@Stable
class RowCarry internal constructor(
    density: Density,
) {
    internal val pull = with(density) { RowPull(RowCarryTokens.PullLimit.toPx(), RowCarryTokens.PullDistance.toPx()) }
}

/** A [RowCarry] for the rows of one list. */
@Composable
fun rememberRowCarry(): RowCarry {
    val density = LocalDensity.current
    return remember(density) { RowCarry(density) }
}
