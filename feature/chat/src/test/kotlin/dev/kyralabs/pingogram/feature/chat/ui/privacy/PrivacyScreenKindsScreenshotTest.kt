package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.content.rememberSampleMinithumbnail
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyKindsFixtures as Fixtures

/** Goldens of a hidden rich message, poll and checklist (FR-X25), and of their tonal cover below Android 12. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenKindsScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun richLight() = capture(ScreenshotVariant.Light, "richLight") { listOf(rich()) }

    @Test
    fun richDark() = capture(ScreenshotVariant.Dark, "richDark") { listOf(rich()) }

    @Test
    fun pollLight() = capture(ScreenshotVariant.Light, "pollLight") { listOf(poll()) }

    @Test
    fun pollDark() = capture(ScreenshotVariant.Dark, "pollDark") { listOf(poll()) }

    @Test
    fun checklistLight() = capture(ScreenshotVariant.Light, "checklistLight") { listOf(Fixtures.checklist()) }

    @Test
    fun checklistDark() = capture(ScreenshotVariant.Dark, "checklistDark") { listOf(Fixtures.checklist()) }

    @Test
    @Config(sdk = [30], qualifiers = TALL)
    fun tonalCover() = capture(ScreenshotVariant.Light, "tonalCover") { listOf(rich(), poll(), Fixtures.checklist()) }

    @Test
    @Config(fontScale = FONT_SCALE_200, qualifiers = TALL)
    fun largeText() = capture(ScreenshotVariant.Light, "largeText") { listOf(Fixtures.plainText(), rich()) }

    @Composable
    private fun rich() = Fixtures.rich(Fixtures.richPhoto(rememberSampleMinithumbnail()))

    @Composable
    private fun poll() = Fixtures.poll(Fixtures.pollPhoto(rememberSampleMinithumbnail()))

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String,
        bubbles: @Composable () -> List<ChatItem.Bubble>,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalPrivacyScreen provides true) { PrivacyKindsRows(bubbles()) }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        /** A compact phone tall enough for every row of a capture. */
        const val TALL = "w411dp-h1600dp-xxhdpi"
    }
}
