package dev.kyralabs.pingogram.core.ui.haptics

import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A time picker's dial under the finger ([TimeSteps]). */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
class TimeStepsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `each hour and minute the dial goes to is one step, the time it starts at is none`() {
        val haptics = RecordingHaptics()
        val state = TimePickerState(initialHour = 9, initialMinute = 41, is24Hour = true)
        composeRule.setContent { CompositionLocalProvider(*haptics.provided()) { TimeSteps(state) } }
        composeRule.waitForIdle()
        assertEquals(emptyList<Any>(), haptics.played)

        listOf(42, 43, 43).forEach { minute ->
            composeRule.runOnIdle { state.minute = minute }
            composeRule.waitForIdle()
        }
        composeRule.runOnIdle { state.hour = 10 }
        composeRule.waitForIdle()

        assertEquals(List(3) { AppHapticEffect.Step }, haptics.played)
    }
}
