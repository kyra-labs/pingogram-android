package dev.kyralabs.pingogram.feature.media.ui.zoom

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * The tick as a pinch brings a picture to its smallest or its largest size, where it zooms no further: once for each in
 * one gesture, however the fingers tremble there, and none for a picture that is there already.
 */
internal class PinchLimits(
    private val haptics: HapticFeedback? = null,
) {
    private val felt = mutableSetOf<Float>()

    /** The first finger is down: another gesture. */
    fun start() = felt.clear()

    /** The pinch zoomed the picture [from] one scale [to] another, within [scales]. */
    fun zoomed(
        from: Float,
        to: Float,
        scales: ClosedFloatingPointRange<Float>,
    ) {
        if (from == to || (to != scales.start && to != scales.endInclusive)) return
        if (felt.add(to)) haptics?.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
}
