package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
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
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyBookmarkScenes as Scenes

/** Goldens of the words held back on a bookmark card and in Saved Messages by tag (FR-X25). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenBookmarkCardsScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun cardLight() = capture("cardLight") { Scenes.CardScene() }

    @Test
    fun cardDark() = capture("cardDark", ScreenshotVariant.Dark) { Scenes.CardScene() }

    @Test
    @Config(sdk = [30])
    fun cardTonal() = capture("cardTonal") { Scenes.CardScene() }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun cardLargeText() = capture("cardLargeText") { Scenes.CardScene() }

    @Test
    fun taggedLight() = capture("taggedLight") { Scenes.TaggedScene() }

    @Test
    fun taggedDark() = capture("taggedDark", ScreenshotVariant.Dark) { Scenes.TaggedScene() }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        scene: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalPrivacyScreen provides true, content = scene)
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }
}
