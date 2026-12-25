package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the composer's bar with its link preview strip (`docs/DESIGN_SYSTEM.md` §6 Composer): in light, dark,
 * AMOLED, high contrast, right to left, at 200% font, on a phone 360 dp wide, and under a reply strip.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = WINDOW)
class ComposerLinkStripScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun amoled() = capture(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = capture(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = capture(ScreenshotVariant.Rtl)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @Test
    @Config(qualifiers = NARROW_WINDOW)
    fun narrow() = capture(ScreenshotVariant.Light, "narrow")

    @Test
    fun withReply() = capture(ScreenshotVariant.Light, "withReply", REPLY)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        bar: ComposerBar? = null,
    ) {
        val strip = ComposerLinkStrip("Example", "How to bake bread at home, step by step")
        composeRule.setContent {
            ScreenshotTheme(variant) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
                        ChatBottomBar(
                            composer = ComposerUiState.Available(canSchedule = true, bar = bar, linkPreview = strip),
                            text = ComposerText(),
                            onSend = {},
                            onFocusChanged = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        val REPLY = ComposerBar.Reply(1, UiText.Plain("Ada Lovelace"), UiText.Plain("Is the meetup still on?"))
    }
}

private const val WINDOW = "w411dp-h280dp-xxhdpi"
private const val NARROW_WINDOW = "w360dp-h280dp-xxhdpi"
