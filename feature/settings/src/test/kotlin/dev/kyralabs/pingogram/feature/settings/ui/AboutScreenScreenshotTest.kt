package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AboutScreenScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    @Config(qualifiers = WITH_SUPPORT)
    fun supportLight() = capture("supportLight", ThemeMode.Light, showsSupport = true)

    @Test
    @Config(qualifiers = WITH_SUPPORT)
    fun supportDark() = capture("supportDark", ThemeMode.Dark, showsSupport = true)

    @Test
    @Config(qualifiers = WITH_SUPPORT_AT_200, fontScale = FONT_SCALE_200)
    fun supportFontScale200() = capture("supportFontScale200", ThemeMode.Light, showsSupport = true)

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        showsSupport: Boolean = false,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        AboutScreen(
            state = AboutUiState(versionName = "0.3.0", showsSupport = showsSupport),
            onEvent = {},
            onOpenLicenses = {},
            onBack = {},
            onOpenLinkSettings = {},
        )
    }
}

/** A phone's width, tall enough for About's header and the "Community" group with both rows. */
private const val WITH_SUPPORT = "w411dp-h1400dp-xxhdpi"

/** The same at 200% font scale. */
private const val WITH_SUPPORT_AT_200 = "w411dp-h2600dp-xxhdpi"
