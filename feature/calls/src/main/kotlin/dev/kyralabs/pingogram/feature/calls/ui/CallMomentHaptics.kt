package dev.kyralabs.pingogram.feature.calls.ui

import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.feature.calls.CallMoment
import kotlinx.coroutines.flow.Flow

/**
 * The hand feels the call's [moments] while its screen shows: `Confirm` as it connects, `Reject` as it ends without the
 * user (`docs/DESIGN_SYSTEM.md` §5). Not with the phone at the ear, where the proximity sensor has turned the display
 * off (`CallService`).
 */
@Composable
internal fun CallMomentHaptics(moments: Flow<CallMoment>) {
    val haptics = LocalAppHaptics.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(moments, haptics, view, lifecycle) {
        moments.flowWithLifecycle(lifecycle).collect { moment ->
            if (view.display?.state == Display.STATE_OFF) return@collect
            haptics.performHapticFeedback(
                when (moment) {
                    CallMoment.Connected -> HapticFeedbackType.Confirm
                    CallMoment.Ended -> HapticFeedbackType.Reject
                },
            )
        }
    }
}
