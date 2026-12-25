package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.feature.chat.ui.preview.SlowModePreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of a message a group in slow mode refused for not coming alone (`docs/DESIGN_SYSTEM.md` §2.2): its label is
 * wider than the room under a bubble, so it takes two lines, and three at 200% font, with no letter cut by its corners
 * and the icon beside them. Light and dark on a compact phone, and light at 360 dp and at 200% font.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class NotSentSlowModeScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    @Config(qualifiers = NARROW)
    fun w360dp() = capture(ScreenshotVariant.Light, "w360dp")

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                ChatScreen(state = SlowModePreviewData.refused, onEvent = {}, onBack = {})
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val NARROW = "w360dp-h780dp-xxhdpi"
    }
}
