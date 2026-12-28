package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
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
import org.robolectric.annotation.Config

/**
 * The Message menu page (owner decision 2026-12-28): either choice in light and dark, 200% font scale, a wide window,
 * a phone turned sideways and the audit's variants (`docs/DESIGN_SYSTEM.md` §12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MessageMenuPageScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    fun fromBottomLight() = capture("fromBottomLight", ThemeMode.Light, MessageMenuStyle.FromBottom)

    @Test
    fun fromBottomDark() = capture("fromBottomDark", ThemeMode.Dark, MessageMenuStyle.FromBottom)

    @Test
    @Config(qualifiers = TALL, fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200", ThemeMode.Light)

    @Test
    @Config(qualifiers = EXPANDED)
    fun wide() = capture("wide", ThemeMode.Light)

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun landscape() = capture("landscape", ThemeMode.Light)

    @Test
    fun amoled() = captureAudit(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = captureAudit(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = captureAudit(ScreenshotVariant.Rtl)

    private fun captureAudit(variant: ScreenshotVariant) =
        composeRule.captureScreen(javaClass, variant.goldenName, variant) {
            MessageMenuPage(MessageMenuPageUiState(MessageMenuStyle.NextToMessage), {}, {})
        }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        style: MessageMenuStyle = MessageMenuStyle.NextToMessage,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        MessageMenuPage(MessageMenuPageUiState(style), {}, {})
    }

    private companion object {
        /** Higher than a phone, so the whole page shows at 200% font scale. */
        const val TALL = "w411dp-h1500dp-xxhdpi"
        const val LANDSCAPE = "w891dp-h411dp-land-xxhdpi"
    }
}
