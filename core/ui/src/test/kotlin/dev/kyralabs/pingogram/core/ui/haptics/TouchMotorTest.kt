package dev.kyralabs.pingogram.core.ui.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.Vibrator
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowVibrator

/**
 * What a phone's motor plays for the app's own effects (`docs/adr/0057-touch-vibration.md`), and which phones play the
 * standard effect that comes closest instead.
 */
@RunWith(RobolectricTestRunner::class)
class TouchMotorTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private val vibrator: ShadowVibrator = shadowOf(context.getSystemService(Vibrator::class.java))

    /** The standard effects, in order. */
    private val standard = mutableListOf<HapticFeedbackType>()

    private var now = 0L

    private val haptics =
        PhoneHaptics(
            standard =
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        standard += hapticFeedbackType
                    }
                },
            motor = TouchMotor(context),
            now = { now },
        )

    /** The primitives of the last vibration with their strength; each vibration replaces the one before. */
    private val primitives get() = vibrator.primitiveSegmentsInPrimitiveEffects.map { it.id to it.scale }

    /** What Android takes the last vibration for. */
    private val usage get() = (vibrator.vibrationAttributesFromLastVibration as VibrationAttributes).usage

    @Before
    fun aPhoneThatCan() = phone()

    private fun phone(
        controlsStrength: Boolean = true,
        supported: List<Int> = listOf(PRIMITIVE_LOW_TICK, PRIMITIVE_CLICK),
        millis: Int = 12,
    ) {
        vibrator.setHasVibrator(true)
        vibrator.setHasAmplitudeControl(controlsStrength)
        vibrator.setSupportedPrimitives(supported)
        listOf(PRIMITIVE_LOW_TICK, PRIMITIVE_CLICK).forEach { vibrator.setPrimitiveDurations(it, millis) }
    }

    @Test
    fun `each effect plays its primitive at its strength`() {
        val played =
            listOf(
                AppHapticEffect.Step,
                AppHapticEffect.Threshold,
                AppHapticEffect.Pull(0f),
                AppHapticEffect.Pull(1f),
                AppHapticEffect.Landing,
            ).map { effect ->
                now += SECOND
                haptics.perform(effect)
                primitives.single()
            }

        assertEquals(
            listOf(
                PRIMITIVE_LOW_TICK to 0.3f,
                PRIMITIVE_CLICK to 0.7f,
                PRIMITIVE_LOW_TICK to 0.2f,
                PRIMITIVE_LOW_TICK to 0.5f,
                PRIMITIVE_LOW_TICK to 1f,
            ),
            played,
        )
        assertEquals(emptyList<HapticFeedbackType>(), standard)
    }

    @Test
    fun `a heartbeat is a strong click and a soft one in turn`() {
        val played =
            List(4) { beat ->
                haptics.perform(AppHapticEffect.Heartbeat(beat))
                primitives.single()
            }

        assertEquals(listOf(1f, 0.5f, 1f, 0.5f).map { PRIMITIVE_CLICK to it }, played)
        assertEquals(emptyList<HapticFeedbackType>(), standard)
    }

    @Test
    fun `it plays as touch feedback, which the phone's own setting controls`() {
        haptics.perform(AppHapticEffect.Step)

        assertEquals(VibrationAttributes.USAGE_TOUCH, usage)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.S_V2])
    fun `before Android 13 it plays as the sound of a touch, which Android takes for the same`() {
        haptics.perform(AppHapticEffect.Step)

        assertEquals(listOf(PRIMITIVE_LOW_TICK to 0.3f), primitives)
        assertEquals(VibrationAttributes.USAGE_TOUCH, usage)
    }

    @Test
    fun `without control over the strength the standard effects play`() {
        phone(controlsStrength = false)

        performAll()

        assertEquals(STANDARD, standard)
        assertEquals(emptyList<Pair<Int, Float>>(), primitives)
    }

    @Test
    fun `a primitive listed with a length of 0 ms counts as missing`() {
        phone(millis = 0)

        performAll()

        assertEquals(STANDARD, standard)
        assertEquals(emptyList<Pair<Int, Float>>(), primitives)
    }

    @Test
    fun `where one primitive is missing, only its effects are the standard ones`() {
        phone(supported = listOf(PRIMITIVE_CLICK))

        performAll()

        assertEquals(listOf(HapticFeedbackType.SegmentFrequentTick, HapticFeedbackType.SegmentTick), standard)
        assertEquals(listOf(PRIMITIVE_CLICK to 0.7f), primitives)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.R])
    fun `before Android 12 the standard effects play`() {
        performAll()

        assertEquals(STANDARD, standard)
    }

    @Test
    fun `the phone is asked at the first effect, and only once`() {
        phone(supported = emptyList())
        val asLate = PhoneHaptics(NoFeedback, TouchMotor(context)) { now }
        phone()
        asLate.perform(AppHapticEffect.Step)
        assertEquals(listOf(PRIMITIVE_LOW_TICK to 0.3f), primitives)

        phone(supported = emptyList())
        asLate.perform(AppHapticEffect.Landing)
        assertEquals(listOf(PRIMITIVE_LOW_TICK to 1f), primitives)
    }

    @Test
    fun `a pull's grain comes at most every 60 ms, and holds back no threshold`() {
        haptics.perform(AppHapticEffect.Pull(0f))
        now = 59
        haptics.perform(AppHapticEffect.Pull(1f))
        assertEquals(listOf(PRIMITIVE_LOW_TICK to 0.2f), primitives)

        haptics.perform(AppHapticEffect.Threshold)
        assertEquals(listOf(PRIMITIVE_CLICK to 0.7f), primitives)

        now = 60
        haptics.perform(AppHapticEffect.Pull(1f))
        assertEquals(listOf(PRIMITIVE_LOW_TICK to 0.5f), primitives)
    }

    private fun performAll() =
        listOf(AppHapticEffect.Step, AppHapticEffect.Pull(0.5f), AppHapticEffect.Landing, AppHapticEffect.Threshold)
            .forEach(haptics::perform)

    private object NoFeedback : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
    }

    private companion object {
        const val SECOND = 1_000L

        /** What [performAll] plays on a phone without the primitives: nothing for the grain of a pull. */
        val STANDARD =
            listOf(
                HapticFeedbackType.SegmentFrequentTick,
                HapticFeedbackType.SegmentTick,
                HapticFeedbackType.GestureThresholdActivate,
            )
    }
}
