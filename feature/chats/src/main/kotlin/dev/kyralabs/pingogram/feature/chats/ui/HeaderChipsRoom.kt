package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * How tall [HeaderShortcutChips] are with the gap above them, in pixels as they last measured, for the header's room
 * ([headerChipsRoom]). Main thread only, as composition is.
 */
@Stable
internal class HeaderChipsRoom {
    /** The measured height, or [UNMEASURED]. */
    var height by mutableIntStateOf(UNMEASURED)
        private set

    /** Measured before: a new height animates; the first one is taken at once. */
    var settled by mutableStateOf(false)
        private set

    fun report(measured: Int) {
        if (measured == height) return
        settled = height != UNMEASURED
        height = measured
    }

    companion object {
        const val UNMEASURED = -1
    }
}

/**
 * The room the header gives its chips while they [shows]: their measured height, one line of chips until they
 * measured, growing and shrinking with them on the motion scheme's spring once they did. A first measurement of one
 * line, the estimate's height to the pixel, composes nothing again.
 */
@Composable
internal fun headerChipsRoom(
    room: HeaderChipsRoom,
    shows: Boolean,
): State<Dp> {
    val density = LocalDensity.current
    val gap = MaterialTheme.spacing.small
    val currentShows by rememberUpdatedState(shows)
    val target by remember(room, density, gap) {
        derivedStateOf {
            with(density) {
                when {
                    !currentShows -> {
                        0.dp
                    }

                    room.height == HeaderChipsRoom.UNMEASURED -> {
                        AssistChipDefaults.Height.roundToPx().toDp() +
                            gap.roundToPx().toDp()
                    }

                    else -> {
                        room.height.toDp()
                    }
                }
            }
        }
    }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
    // Read by the header's height, in its content lambda, as the Focus pill's room is.
    return animateDpAsState(
        targetValue = target,
        animationSpec = if (room.settled) spatial else snap(),
        label = "headerChipsRoom",
    )
}
