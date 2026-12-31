package dev.kyralabs.pingogram.core.ui.haptics

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * The haptic of a tap on one of several options, a radio row, a connected button or a color (`docs/DESIGN_SYSTEM.md`
 * §5): a `SegmentTick`, or nothing on the option that [isChosen] already, as nothing changes.
 */
fun HapticFeedback.performChoice(isChosen: Boolean) {
    if (!isChosen) performHapticFeedback(HapticFeedbackType.SegmentTick)
}
