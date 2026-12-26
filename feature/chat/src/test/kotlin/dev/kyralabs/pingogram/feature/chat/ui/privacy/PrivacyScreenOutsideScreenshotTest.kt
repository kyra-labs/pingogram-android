package dev.kyralabs.pingogram.feature.chat.ui.privacy

import android.graphics.Color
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
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOutsideScenes as Scenes

/** Goldens of a message's words held back outside its bubble (FR-X25): the pinned bar, the strip and the sheets. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenOutsideScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** A picture plain enough to see, should the bar show it. */
    private val requests = PrivacyImageRequests(Color.MAGENTA)

    @After
    fun uninstall() = requests.uninstall()

    @Test
    fun pinnedLight() = capture("pinnedLight") { Scenes.PinnedScene() }

    @Test
    fun replyStripLight() = capture("replyStripLight") { Scenes.StripScene(Scenes.reply) }

    @Test
    fun editStripLight() = capture("editStripLight") { Scenes.StripScene(Scenes.edit) }

    @Test
    fun bookmarkLight() = capture("bookmarkLight") { Scenes.BookmarkScene() }

    @Test
    fun reminderLight() = capture("reminderLight") { Scenes.ReminderScene() }

    @Test
    fun replyElsewhereLight() = capture("replyElsewhereLight") { Scenes.ReplyElsewhereScene() }

    @Test
    fun barsDark() = capture("barsDark", ScreenshotVariant.Dark) { Scenes.BarsScene() }

    @Test
    @Config(sdk = [30])
    fun barsTonal() = capture("barsTonal") { Scenes.BarsScene() }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun barsLargeText() = capture("barsLargeText") { Scenes.BarsScene() }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        scene: @Composable () -> Unit,
    ) {
        requests.install(composeRule.activity)
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalPrivacyScreen provides true, content = scene)
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }
}
