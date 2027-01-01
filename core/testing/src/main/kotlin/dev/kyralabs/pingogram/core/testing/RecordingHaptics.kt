package dev.kyralabs.pingogram.core.testing

import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.AppHaptics
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics

/**
 * [AppHaptics] that moves no motor and keeps what it was asked for in [played], in order, however close to each other:
 * a [HapticFeedbackType] for Android's effects, an [AppHapticEffect] for the app's own.
 *
 * A test hands it to its content with [provided].
 */
class RecordingHaptics : AppHaptics {
    private val asked = mutableListOf<Any>()

    /** What was played so far, in order. */
    val played: List<Any> get() = asked.toList()

    /**
     * As the app's own and as Compose's, which plays `LongPress` by itself after each `onLongClick`, for
     * `CompositionLocalProvider(*haptics.provided())`.
     */
    fun provided(): Array<ProvidedValue<*>> = arrayOf(LocalAppHaptics provides this, LocalHapticFeedback provides this)

    override val isOn = true

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        asked += hapticFeedbackType
    }

    override fun perform(effect: AppHapticEffect) {
        asked += effect
    }
}
