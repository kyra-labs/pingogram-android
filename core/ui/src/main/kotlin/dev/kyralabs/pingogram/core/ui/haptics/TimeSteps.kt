package dev.kyralabs.pingogram.core.ui.haptics

import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop

/** The finger feels each hour and each minute it goes to on a time picker's dial ([AppHapticEffect.Step]). */
@Composable
fun TimeSteps(state: TimePickerState) {
    val haptics = LocalAppHaptics.current
    LaunchedEffect(state, haptics) {
        snapshotFlow { state.hour to state.minute }.drop(1).collect { haptics.perform(AppHapticEffect.Step) }
    }
}
