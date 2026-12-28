package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.MessagePreviewDemo
import dev.kyralabs.pingogram.feature.settings.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import dev.kyralabs.pingogram.feature.settings.ui.chatlist.CompactListDemo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The drawings below "Compact chat list" and "Message previews", each with its switch off, then on: light, dark, the
 * audit's variants, twice the font size, and a frame from the middle of both turning on. Their rows are in the goldens
 * of their pages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = WINDOW)
class SwitchDemosScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = composeRule.captureScreen(javaClass, "light", ThemeMode.Light) { BothStates() }

    @Test
    fun dark() = composeRule.captureScreen(javaClass, "dark", ThemeMode.Dark) { BothStates() }

    @Test
    fun amoled() = captureAudit(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = captureAudit(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = captureAudit(ScreenshotVariant.Rtl)

    @Test
    @Config(qualifiers = TALL_WINDOW, fontScale = FONT_SCALE_200)
    fun fontScale200() = composeRule.captureScreen(javaClass, "fontScale200", ThemeMode.Light) { BothStates() }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun turningOnLight() {
        var on by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) { Demos { on } }
        }
        composeRule.waitForIdle()
        on = true
        repeat(MIDWAY_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.turningOnLight.png")
    }

    private fun captureAudit(variant: ScreenshotVariant) =
        composeRule.captureScreen(javaClass, variant.goldenName, variant) { BothStates() }
}

@Composable
private fun BothStates() {
    Column {
        Demos { false }
        Demos { true }
    }
}

/** Both drawings, about as wide as in their rows. */
@Composable
private fun Demos(on: () -> Boolean) {
    Column(
        Modifier.padding(horizontal = MaterialTheme.spacing.extraExtraLarge, vertical = MaterialTheme.spacing.small),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large),
    ) {
        CompactListDemo(compact = on())
        MessagePreviewDemo(showPreview = on(), enabled = true)
    }
}

private const val WINDOW = "w360dp-h720dp-xxhdpi"
private const val TALL_WINDOW = "w360dp-h1000dp-xxhdpi"

private const val MIDWAY_FRAMES = 6
