package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * How far the gallery grip is pulled, in pixels: up is negative. The finger's travel is resisted, so the pull slows
 * towards [maxPull], and a `SegmentTick` haptic marks each [tickPx] of it. [release] springs it back to rest.
 */
@Stable
internal class GalleryPullState(
    private val maxPull: Float,
    private val tickPx: Float,
    private val haptics: HapticFeedback,
    private val spring: FiniteAnimationSpec<Float>,
) {
    var offset by mutableFloatStateOf(0f)
        private set
    private var lastTick by mutableIntStateOf(0)

    fun pull(raw: Float) {
        offset = sign(raw) * maxPull * (1f - exp(-abs(raw) / maxPull))
        val tick = (abs(offset) / tickPx).toInt()
        if (tick != lastTick) {
            lastTick = tick
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    suspend fun release(velocity: Float = 0f) {
        lastTick = 0
        val resistance = 1f - abs(offset) / maxPull
        animate(offset, 0f, initialVelocity = velocity * resistance, animationSpec = spring) { value, _ ->
            offset =
                value
        }
    }
}

@Composable
internal fun rememberGalleryPullState(): GalleryPullState {
    val spacing = MaterialTheme.spacing
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val maxPull = with(density) { (spacing.extraExtraLarge * 2).toPx() }
    val tickPx = with(density) { spacing.small.toPx() }
    return remember(maxPull, tickPx, haptics, spring) { GalleryPullState(maxPull, tickPx, haptics, spring) }
}
