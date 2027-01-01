package dev.kyralabs.pingogram.feature.calls.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The call screens are activities of their own, so each setting of the app's theme has to reach theirs too. */
@RunWith(RobolectricTestRunner::class)
class CallThemeTest {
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
    fun `touches vibrate as the setting says`() {
        var settings by mutableStateOf(AppearanceSettings())
        var vibrates = { false }
        composeRule.setContent {
            composeRule.activity.CallTheme(settings) {
                val haptics = LocalAppHaptics.current
                vibrates = { haptics.isOn }
            }
        }
        composeRule.waitForIdle()
        assertTrue(vibrates())

        settings = AppearanceSettings(touchVibration = false)
        composeRule.waitForIdle()
        assertFalse(vibrates())
    }
}
