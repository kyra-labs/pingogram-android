package dev.kyralabs.pingogram.core.ui.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.annotation.RequiresApi

/** A short pulse that phones with a good motor have built in. */
internal enum class TouchPrimitive {
    /** The faintest one, a dull tick. */
    LowTick,

    /** A crisp click. */
    Click,
}

/**
 * The phone's motor, for the app's own effects: single primitives at a strength of their own.
 *
 * A phone plays them only on Android 12 or later, with a motor whose strength can be controlled, and with a length
 * above 0 ms: some phones list a primitive that they don't have, with a length of 0. What the phone can play is asked
 * for once, when the first effect needs it and not as the app starts: every answer is a call to the system.
 *
 * Each plays as touch feedback, so the phone's own setting for that decides how strong it is, or that it is off.
 */
internal class TouchMotor(
    private val context: Context,
) {
    private val vibrator by lazy(LazyThreadSafetyMode.NONE) { context.getSystemService(Vibrator::class.java) }

    private val playable: Set<TouchPrimitive> by lazy(LazyThreadSafetyMode.NONE) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) playablePrimitives() else emptySet()
    }

    /** Plays [primitive] at [scale] of its strength, 0 to 1; false where the phone can't, and nothing played. */
    fun play(
        primitive: TouchPrimitive,
        scale: Float,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || primitive !in playable) return false
        vibrate(VibrationEffect.startComposition().addPrimitive(primitive.id, scale).compose())
        return true
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun playablePrimitives(): Set<TouchPrimitive> {
        val motor = vibrator?.takeIf { it.hasAmplitudeControl() } ?: return emptySet()
        return TouchPrimitive.entries.filterTo(mutableSetOf()) { primitive ->
            motor.areAllPrimitivesSupported(primitive.id) && motor.getPrimitiveDurations(primitive.id).all { it > 0 }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun vibrate(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION") // The only way to say what it is for before Android 13.
            vibrator?.vibrate(effect, SONIFICATION)
        }
    }

    private companion object {
        val SONIFICATION: AudioAttributes =
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()
    }
}

@get:RequiresApi(Build.VERSION_CODES.S)
private val TouchPrimitive.id: Int
    get() =
        when (this) {
            TouchPrimitive.LowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            TouchPrimitive.Click -> VibrationEffect.Composition.PRIMITIVE_CLICK
        }
