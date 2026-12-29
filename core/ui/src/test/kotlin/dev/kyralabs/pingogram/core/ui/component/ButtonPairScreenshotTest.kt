package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of [ButtonPair] (`docs/DESIGN_SYSTEM.md` §6 "Two buttons"): at the two ends, together at the end, and
 * stacked where the texts are too long; light, dark, right to left and 200% font. Brand colors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ButtonPairScreenshotTest {
    @Test
    fun light() = capture()

    @Test
    fun dark() = capture(ThemeMode.Dark)

    @Test
    fun rtl() = capture(layoutDirection = LayoutDirection.Rtl)

    @Test
    @Config(fontScale = 2f)
    fun fontScale200() = capture()

    private fun capture(
        themeMode: ThemeMode = ThemeMode.Light,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) = captureRoboImage {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surface) { ButtonPairSamples() }
            }
        }
    }
}
