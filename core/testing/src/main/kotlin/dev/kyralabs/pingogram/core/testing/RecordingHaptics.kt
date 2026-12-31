package dev.kyralabs.pingogram.core.testing

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * [HapticFeedback] that moves no motor and keeps what it was asked for in [played], in order. A test provides it as
 * `LocalHapticFeedback`, so Compose's own calls are in [played] too: `combinedClickable` plays `LongPress` by itself
 * after each `onLongClick`.
 */
class RecordingHaptics : HapticFeedback {
    private val asked = mutableListOf<HapticFeedbackType>()

    /** What was played so far, in order. */
    val played: List<HapticFeedbackType> get() = asked.toList()

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        asked += hapticFeedbackType
    }
}
