package dev.kyralabs.pingogram.core.ui.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * What a finger feels as it pulls something towards the line from which letting go does something: a grain that gets
 * stronger on the way ([AppHapticEffect.Pull]), each time it has gone [step] pixels further, and
 * [AppHapticEffect.Threshold] as it passes the line. Nothing past the line, nor on the way back.
 */
@Stable
class PullHaptics(
    private val haptics: AppHaptics,
    private val step: Float,
) {
    private var felt = 0f
    private var isPast = false

    /** A finger takes the pull where it is, [distance] pixels far with the line at [line]: nothing vibrates yet. */
    fun start(
        distance: Float,
        line: Float,
    ) {
        felt = distance
        isPast = isPast(distance, line)
    }

    /** The finger has the pull [distance] pixels far, with the line at [line]. */
    fun pulledTo(
        distance: Float,
        line: Float,
    ) {
        val isPastNow = isPast(distance, line)
        when {
            isPastNow -> if (!isPast) haptics.perform(AppHapticEffect.Threshold)
            distance >= felt + step -> haptics.perform(AppHapticEffect.Pull(distance / line))
            distance >= felt -> return
        }
        felt = distance
        isPast = isPastNow
    }

    private fun isPast(
        distance: Float,
        line: Float,
    ) = line > 0f && distance >= line
}

/** The [PullHaptics] of a gesture in this composition. */
@Composable
fun rememberPullHaptics(): PullHaptics {
    val haptics = LocalAppHaptics.current
    val step = with(LocalDensity.current) { GrainStep.toPx() }
    return remember(haptics, step) { PullHaptics(haptics, step) }
}

/** How much further a pull goes between two grains, so a slow one does not hum. */
private val GrainStep = 3.dp
