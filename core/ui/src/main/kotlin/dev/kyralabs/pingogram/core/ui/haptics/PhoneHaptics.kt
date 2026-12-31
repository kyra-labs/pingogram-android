package dev.kyralabs.pingogram.core.ui.haptics

import android.os.SystemClock
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * [AppHaptics] on a phone: [standard] plays Android's effects and [motor] the app's own, or [standard] the one that
 * comes closest to it where the phone can't; nothing while [isOn] says no. [now] is the time in milliseconds.
 *
 * Two [AppHapticEffect.Threshold] are at least [THRESHOLD_GAP_MILLIS] apart, so a finger that trembles at the line does
 * not rattle, and two [AppHapticEffect.Pull] at least [PULL_GAP_MILLIS], so the motor comes to rest between them.
 */
internal class PhoneHaptics(
    private val standard: HapticFeedback,
    private val motor: TouchMotor,
    private val on: () -> Boolean = { true },
    private val now: () -> Long = SystemClock::uptimeMillis,
) : AppHaptics {
    private val thresholds = Gap(THRESHOLD_GAP_MILLIS)
    private val pulls = Gap(PULL_GAP_MILLIS)

    override val isOn: Boolean get() = on()

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        if (isOn) standard.performHapticFeedback(hapticFeedbackType)
    }

    override fun perform(effect: AppHapticEffect) {
        if (isOn) play(effect)
    }

    private fun play(effect: AppHapticEffect) {
        val comesTooSoon =
            when (effect) {
                AppHapticEffect.Threshold -> !thresholds.isOver(now())
                is AppHapticEffect.Pull -> !pulls.isOver(now())
                AppHapticEffect.Step, AppHapticEffect.Landing, is AppHapticEffect.Heartbeat -> false
            }
        if (comesTooSoon) return
        val played =
            when (effect) {
                AppHapticEffect.Step -> motor.play(TouchPrimitive.LowTick, STEP_SCALE)
                AppHapticEffect.Threshold -> motor.play(TouchPrimitive.Click, THRESHOLD_SCALE)
                is AppHapticEffect.Pull -> motor.play(TouchPrimitive.LowTick, pullScale(effect.progress))
                AppHapticEffect.Landing -> motor.play(TouchPrimitive.LowTick, LANDING_SCALE)
                is AppHapticEffect.Heartbeat -> motor.play(TouchPrimitive.Click, beatScale(effect.beat))
            }
        if (!played) effect.standard()?.let(standard::performHapticFeedback)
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

        // How strong each primitive plays, as the owner felt and chose them on a Galaxy S24 Ultra (ADR 0057).
        const val STEP_SCALE = 0.3f
        const val THRESHOLD_SCALE = 0.7f
        const val PULL_SCALE_FROM = 0.2f
        const val PULL_SCALE_TO = 0.5f
        const val LANDING_SCALE = 1f
        const val STRONG_BEAT_SCALE = 1f
        const val SOFT_BEAT_SCALE = 0.5f

        private fun pullScale(progress: Float): Float =
            PULL_SCALE_FROM + (PULL_SCALE_TO - PULL_SCALE_FROM) * progress.coerceIn(0f, 1f)

        private fun beatScale(beat: Int): Float = if (beat % 2 == 0) STRONG_BEAT_SCALE else SOFT_BEAT_SCALE
    }
}

/** The standard effect in place of this one where the phone can't play it; null: nothing, as it only adds to a pull. */
private fun AppHapticEffect.standard(): HapticFeedbackType? =
    when (this) {
        AppHapticEffect.Step -> HapticFeedbackType.SegmentFrequentTick
        AppHapticEffect.Threshold -> HapticFeedbackType.GestureThresholdActivate
        is AppHapticEffect.Pull -> null
        AppHapticEffect.Landing -> HapticFeedbackType.SegmentTick
        is AppHapticEffect.Heartbeat -> HapticFeedbackType.Confirm.takeIf { beat == 0 }
    }
