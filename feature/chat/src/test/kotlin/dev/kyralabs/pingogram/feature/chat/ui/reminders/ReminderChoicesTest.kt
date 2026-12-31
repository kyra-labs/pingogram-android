package dev.kyralabs.pingogram.feature.chat.ui.reminders

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.ReminderEvent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The times a reminder's sheet offers are one radio group, and choosing another one ticks. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ReminderChoicesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `another time ticks, the one already chosen does not`() {
        val haptics = RecordingHaptics()
        val events = mutableListOf<ReminderEvent>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    Surface { ReminderSheetContent(ReminderSheetPreviewData.new, onEvent = { events += it }) }
                }
            }
        }

        composeRule.onNodeWithText("Sun, 9:00 AM").performClick()
        assertEquals(emptyList<Any>(), haptics.played)

        composeRule.onNodeWithText("11:30 PM").performClick()
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
        assertEquals(ReminderEvent.Choose(ReminderChoice.InOneHour), events.last())
    }
}
