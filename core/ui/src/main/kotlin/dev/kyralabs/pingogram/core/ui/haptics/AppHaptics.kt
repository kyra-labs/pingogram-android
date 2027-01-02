package dev.kyralabs.pingogram.core.ui.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Every vibration under the finger (`docs/DESIGN_SYSTEM.md` §5, `docs/adr/0057-touch-vibration.md`): Android's
 * standard effects as a [HapticFeedback], so they feel as in the rest of the phone, and the app's own ([perform]),
 * which features name by what they mean and never by a pattern.
 * [PingogramTheme][dev.kyralabs.pingogram.core.ui.theme.PingogramTheme] provides it as [LocalAppHaptics].
 *
 * Called on the main thread only, as gestures and effects are.
 */
@Stable
interface AppHaptics : HapticFeedback {
    /**
     * Whether anything vibrates: Settings → Appearance → "Touch vibration". Only a view that vibrates by itself has to
     * ask; what is played here while it is off is silent.
     */
    val isOn: Boolean

    /** Plays [effect]: the phone's best version of it, or nothing where it comes too soon after the last one. */
    fun perform(effect: AppHapticEffect)
}

/** What a vibration of the app's own tells the finger. */
@Immutable
sealed interface AppHapticEffect {
    /** One of many small steps under a finger: a letter of an index, a message slid over, a minute. */
    data object Step : AppHapticEffect

    /** A swipe or pull passed its line: letting go now does something, or no longer does. */
    data object Threshold : AppHapticEffect

    /** A pull on its way to its line, [progress] of it done, 0 to 1: a grain that gets stronger. */
    data class Pull(
        val progress: Float,
    ) : AppHapticEffect

    /** A row the finger moved was put down. */
    data object Landing : AppHapticEffect

    /**
     * Beat number [beat] of a heartbeat, from 0: a strong one, a soft one, and so on. On a phone that can't play them,
     * the first is a `Confirm` and the others are nothing.
     */
    data class Heartbeat(
        val beat: Int,
    ) : AppHapticEffect
}

/**
 * The app's [AppHaptics]. Unlike `LocalHapticFeedback`, which each dialog, menu and sheet sets back to its own
 * window's, it reaches them all. Without the theme (a component's own preview or test) nothing vibrates.
 */
val LocalAppHaptics: ProvidableCompositionLocal<AppHaptics> = staticCompositionLocalOf { SilentHaptics }

/**
 * The enclosing theme's [AppHaptics] in a theme inside another, so the phone is asked once; else one of its own, silent
 * while [touchVibration] is off. It asks as it plays, so a gesture that holds on to it follows the switch too.
 */
@Composable
internal fun rememberAppHaptics(touchVibration: Boolean): AppHaptics {
    val enclosing = LocalAppHaptics.current
    val standard = LocalHapticFeedback.current
    val context = LocalContext.current
    val isOn = rememberUpdatedState(touchVibration)
    return remember(enclosing, standard, context) {
        if (enclosing !== SilentHaptics) enclosing else PhoneHaptics(standard, TouchMotor(context), isOn::value)
    }
}

/**
 * [content] in a window of its own, whose Compose components (a long press, the selection of text) vibrate through
 * [LocalAppHaptics] too, so "Touch vibration" reaches them. The theme does the same for the app's window, and
 * [PingogramBottomSheet][dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet] for every sheet; a dialog or
 * menu with a text field or a long press calls it itself, as each window sets Compose's feedback back to the
 * platform's.
 */
@Composable
fun WindowHaptics(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalHapticFeedback provides LocalAppHaptics.current, content = content)

private object SilentHaptics : AppHaptics {
    override val isOn = false

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit

    override fun perform(effect: AppHapticEffect) = Unit
}
