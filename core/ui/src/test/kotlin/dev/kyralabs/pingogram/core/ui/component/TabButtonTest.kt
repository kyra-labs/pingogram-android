package dev.kyralabs.pingogram.core.ui.component

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** [TabButton]'s light tick: for a tap that changes the tab, and for nothing else. */
@RunWith(RobolectricTestRunner::class)
class TabButtonTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a tap on another tab ticks, on the tab that shows it does not`() {
        val haptics = RecordingHaptics()
        val tapped = mutableListOf<String>()
        var shown by mutableStateOf("One")
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    Row {
                        listOf("One", "Two").forEach { tab ->
                            TabButton(
                                checked = tab == shown,
                                onCheckedChange = { tapped += tab },
                                shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                                colors = ToggleButtonDefaults.colors(),
                            ) { Text(tab) }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithText("One").performClick()
        assertEquals(emptyList<Any>(), haptics.played)

        composeRule.onNodeWithText("Two").performClick()
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)

        // As a swipe between the tabs' pages changes it.
        shown = "Two"
        composeRule.waitForIdle()
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
        assertEquals("the current tab's tap still reaches the page", listOf("One", "Two"), tapped)
    }
}
