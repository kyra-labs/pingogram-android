package dev.kyralabs.pingogram.feature.settings.ui.contributors

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Goldens of the whole Contributors page on a phone: light, dark, and at 200% font scale. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = WHOLE)
class ContributorsScreenScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    @Config(qualifiers = WHOLE_AT_200, fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200", ThemeMode.Light)

    private fun capture(
        name: String,
        themeMode: ThemeMode,
    ) = composeRule.captureScreen(javaClass, name, themeMode) { ContributorsScreen(onBack = {}) }
}

/** A phone's width, tall enough for the whole page. */
private const val WHOLE = "w411dp-h1100dp-xxhdpi"

/** The same at 200% font scale. */
private const val WHOLE_AT_200 = "w411dp-h1500dp-xxhdpi"
