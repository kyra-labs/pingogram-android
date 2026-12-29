package dev.kyralabs.pingogram.feature.settings.ui.privacyscreen

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.EXPANDED
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Privacy screen page (`REQUIREMENTS.md` FR-X25): on and off, right to left, at 200% font scale, on an expanded
 * window, with one sample shown, with the tonal cover before Android 12, and loading.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenPageScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun onLight() = capture("onLight", ThemeMode.Light, enabled = true)

    @Test
    fun onDark() = capture("onDark", ThemeMode.Dark, enabled = true)

    @Test
    fun offLight() = capture("offLight", ThemeMode.Light, enabled = false)

    @Test
    fun offDark() = capture("offDark", ThemeMode.Dark, enabled = false)

    @Test
    fun onRtl() =
        composeRule.captureScreen(javaClass, "onRtl", ScreenshotVariant.Rtl) {
            PrivacyScreenPage(enabled = true, onEnabledChange = {}, onBack = {})
        }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun onFontScale200() = capture("onFontScale200", ThemeMode.Light, enabled = true)

    @Test
    @Config(qualifiers = EXPANDED)
    fun onExpandedLight() = capture("onExpandedLight", ThemeMode.Light, enabled = true)

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun oneShownLight() {
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                WithoutRipple { PrivacyScreenPage(enabled = true, onEnabledChange = {}, onBack = {}) }
            }
        }
        composeRule.tapFirstSample(
            RuntimeEnvironment.getApplication().getString(R.string.settings_privacy_screen_use),
        )
        composeRule.waitForIdle()
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.oneShownLight.png")
    }

    @Test
    @Config(sdk = [30])
    fun olderAndroidOnLight() = capture("olderAndroidOnLight", ThemeMode.Light, enabled = true)

    @Test
    fun loading() = capture("loading", ThemeMode.Light, enabled = null)

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        enabled: Boolean?,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        PrivacyScreenPage(enabled = enabled, onEnabledChange = {}, onBack = {})
    }
}
