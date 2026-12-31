package dev.kyralabs.pingogram.core.ui.haptics

import android.os.SystemClock
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * [AppHaptics] on a phone: [standard] plays Android's effects, and for the app's own the one that comes closest. [now]
 * is the time in milliseconds.
 *
 * Two [AppHapticEffect.Threshold] are at least [THRESHOLD_GAP_MILLIS] apart, so a finger that trembles at the line does
 * not rattle, and two [AppHapticEffect.Pull] at least [PULL_GAP_MILLIS], so the motor rests between them.
 */
internal class PhoneHaptics(
    private val standard: HapticFeedback,
    private val now: () -> Long = SystemClock::uptimeMillis,
) : AppHaptics {
    private val thresholds = Gap(THRESHOLD_GAP_MILLIS)
    private val pulls = Gap(PULL_GAP_MILLIS)

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) =
        standard.performHapticFeedback(hapticFeedbackType)

    override fun perform(effect: AppHapticEffect) {
        val comesTooSoon =
            when (effect) {
                AppHapticEffect.Threshold -> !thresholds.isOver(now())
                is AppHapticEffect.Pull -> !pulls.isOver(now())
                AppHapticEffect.Step, AppHapticEffect.Landing -> false
            }
        if (!comesTooSoon) effect.standard()?.let(standard::performHapticFeedback)
    }

    /** Whether [millis] passed since the last time it said so. */
    private class Gap(
        private val millis: Long,
    ) {
        private var last: Long? = null

        fun isOver(now: Long): Boolean {
            val over = last?.let { now - it >= millis } ?: true
            if (over) last = now
            return over
        }
    }

    internal companion object {
        const val THRESHOLD_GAP_MILLIS = 100L
        const val PULL_GAP_MILLIS = 60L
    }
}

/** The standard effect for this one; null: nothing, as it only adds to a pull. */
private fun AppHapticEffect.standard(): HapticFeedbackType? =
    when (this) {
        AppHapticEffect.Step -> HapticFeedbackType.SegmentFrequentTick
        AppHapticEffect.Threshold -> HapticFeedbackType.GestureThresholdActivate
        is AppHapticEffect.Pull -> null
        AppHapticEffect.Landing -> HapticFeedbackType.SegmentTick
    }
