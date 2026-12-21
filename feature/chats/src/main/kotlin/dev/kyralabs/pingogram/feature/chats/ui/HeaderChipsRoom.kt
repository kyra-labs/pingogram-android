package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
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

/**
 * How tall [HeaderShortcutChips]' row is, in pixels as they last measured, for the header's room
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
 * The room the header gives its chips while they [shows]: their row's measured height, the chips' 48 dp touch height
 * until it measured, growing and shrinking with it on the motion scheme's spring once it did (a chip taller at a large
 * font). A first measurement of the estimate's height to the pixel composes nothing again.
 */
@Composable
internal fun headerChipsRoom(
    room: HeaderChipsRoom,
    shows: Boolean,
): State<Dp> {
    val density = LocalDensity.current
    // The chips' row is their touch height, unless a large font makes a chip taller.
    val row = LocalMinimumInteractiveComponentSize.current
    val currentShows by rememberUpdatedState(shows)
    val target by remember(room, density, row) {
        derivedStateOf {
            with(density) {
                when {
                    !currentShows -> {
                        0.dp
                    }

                    room.height == HeaderChipsRoom.UNMEASURED -> {
                        row.roundToPx().toDp()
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
