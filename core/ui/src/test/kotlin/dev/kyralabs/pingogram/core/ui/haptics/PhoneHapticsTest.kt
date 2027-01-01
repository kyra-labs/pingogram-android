package dev.kyralabs.pingogram.core.ui.haptics

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * On a phone whose motor can't play the app's own effects ([TouchMotorTest] for one that can): the standard effect for
 * each, and never two thresholds too close.
 */
@RunWith(RobolectricTestRunner::class)
class PhoneHapticsTest {
    private val played = mutableListOf<HapticFeedbackType>()

    private var now = 0L

    private val haptics =
        PhoneHaptics(
            standard =
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        played += hapticFeedbackType
                    }
                },
            motor = TouchMotor(RuntimeEnvironment.getApplication()),
            now = { now },
        )

    @Test
    fun `each effect plays the standard one that comes closest, and a pull nothing`() {
        listOf(AppHapticEffect.Step, AppHapticEffect.Pull(0.5f), AppHapticEffect.Threshold, AppHapticEffect.Landing)
            .forEach(haptics::perform)

        assertEquals(
            listOf(
                HapticFeedbackType.SegmentFrequentTick,
                HapticFeedbackType.GestureThresholdActivate,
                HapticFeedbackType.SegmentTick,
            ),
            played,
        )
    }

    @Test
    fun `a heartbeat is one Confirm, at its first beat`() {
        repeat(6) { beat -> haptics.perform(AppHapticEffect.Heartbeat(beat)) }

        assertEquals(listOf(HapticFeedbackType.Confirm), played)
    }

    @Test
    fun `a finger that trembles at the line feels one threshold in 100 ms`() {
        for (millis in listOf(0L, 40L, 99L, 100L, 150L, 200L)) {
            now = millis
            haptics.perform(AppHapticEffect.Threshold)
        }

        assertEquals(List(3) { HapticFeedbackType.GestureThresholdActivate }, played)
    }

    @Test
    fun `Android's own effects stay Android's, however close to each other`() {
        repeat(2) { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }

        assertEquals(List(2) { HapticFeedbackType.Confirm }, played)
    }
}
