package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.MEDIUM
import dev.kyralabs.pingogram.feature.settings.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Swipe to reply page (`docs/DESIGN_SYSTEM.md` §13.10 "Swipe to reply") with each choice at rest, one halfway
 * through a pick, 200% font scale, and the audit's variants (§12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SwipeToReplyPageScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    fun towardStartLight() = capture("towardStartLight", ThemeMode.Light, SwipeToReplyDirection.TowardStart)

    @Test
    fun offLight() = capture("offLight", ThemeMode.Light, SwipeToReplyDirection.Off)

    @Test
    @Config(qualifiers = TALL, fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200", ThemeMode.Light)

    @Test
    @Config(qualifiers = MEDIUM)
    fun medium() = capture("medium", ThemeMode.Light)

    @Test
    fun amoled() = captureAudit(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = captureAudit(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = captureAudit(ScreenshotVariant.Rtl)

    /** The page [HALFWAY] after "Swipe left" is picked: the received message is back, the user's own on its way. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun demoTowardStart() {
        var direction by mutableStateOf(SwipeToReplyDirection.TowardEnd)
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                SwipeToReplyPage(SwipeToReplyPageUiState(direction), {}, {})
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        direction = SwipeToReplyDirection.TowardStart
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(HALFWAY)
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.demoTowardStart.png")
    }

    private fun captureAudit(variant: ScreenshotVariant) =
        composeRule.captureScreen(javaClass, variant.goldenName, variant) {
            SwipeToReplyPage(SwipeToReplyPageUiState(SwipeToReplyDirection.TowardEnd), {}, {})
        }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        direction: SwipeToReplyDirection = SwipeToReplyDirection.TowardEnd,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        SwipeToReplyPage(SwipeToReplyPageUiState(direction), {}, {})
    }

    private companion object {
        /** Higher than a phone, so the whole page shows at 200% font scale. */
        const val TALL = "w411dp-h1500dp-xxhdpi"
        const val HALFWAY = 400L
    }
}
