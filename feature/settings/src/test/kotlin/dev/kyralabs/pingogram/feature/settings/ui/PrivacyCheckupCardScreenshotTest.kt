package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.feature.settings.ui.preview.SettingsPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The privacy checkup card in Tamil, which puts words before the count and has long names for the buttons, on a phone
 * and at 200 % font scale. The page's goldens show it in English.
 */
@RunWith(RobolectricTestRunner::class)
class PrivacyCheckupCardScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "ta-w411dp-h360dp-xxhdpi")
    fun tamil() = capture("tamil")

    @Test
    @Config(qualifiers = "ta-w411dp-h720dp-xxhdpi", fontScale = FONT_SCALE_200)
    fun tamilFontScale200() = capture("tamilFontScale200")

    private fun capture(name: String) =
        composeRule.captureScreen(javaClass, name, ThemeMode.Light) {
            PrivacyCheckupCard(SettingsPreviewData.privacySecurity, onOpen = {})
        }
}
