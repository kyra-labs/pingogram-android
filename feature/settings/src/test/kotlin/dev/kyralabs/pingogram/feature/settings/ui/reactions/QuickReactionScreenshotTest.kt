package dev.kyralabs.pingogram.feature.settings.ui.reactions

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.domain.model.DoubleTapReactions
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
 * The double-tap page, light and dark, in AMOLED black, high contrast, right to left, a 700 dp window and at twice the
 * font size (`docs/DESIGN_SYSTEM.md` §12), with a custom emoji set elsewhere, and loading. The double tap reacts on
 * others' messages and replies on the user's own (FR-X15); it does nothing on either in `nothingDark`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TALL)
class QuickReactionScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    fun customEmojiLight() = capture("customEmojiLight", ThemeMode.Light, QuickReactionPreviewStates.customEmoji)

    @Test
    fun nothingDark() =
        capture(
            "nothingDark",
            ThemeMode.Dark,
            QuickReactionPreviewStates.content.copy(
                doubleTap = DoubleTapReactions(DoubleTapAction.Nothing, DoubleTapAction.Nothing),
            ),
        )

    @Test
    @Config(qualifiers = COMPACT)
    fun loadingLight() = capture("loadingLight", ThemeMode.Light, QuickReactionPreviewStates.loading)

    @Test
    fun amoled() = captureAudit(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = captureAudit(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = captureAudit(ScreenshotVariant.Rtl)

    @Test
    @Config(qualifiers = MEDIUM)
    fun medium() = captureAudit(ScreenshotVariant.Medium)

    @Test
    @Config(qualifiers = "w411dp-h2500dp-xxhdpi", fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200", ThemeMode.Light)

    /** The first tap on both bubbles, just after "Reply" and "React" were picked. */
    @Test
    fun tappedLight() = captureMidway("tappedLight", TAPPED_FRAMES)

    /** The reply strip and the badge on their way. */
    @Test
    fun pickedMidwayLight() = captureMidway("pickedMidwayLight", MIDWAY_FRAMES)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureMidway(
        name: String,
        frames: Int,
    ) {
        var state by mutableStateOf(QuickReactionPreviewStates.content)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                QuickReactionScreen(state, onEvent = {}, onBack = {})
            }
        }
        composeRule.waitForIdle()
        state = state.copy(doubleTap = DoubleTapReactions(DoubleTapAction.Reply, DoubleTapAction.React))
        repeat(frames) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.$name.png")
    }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        state: QuickReactionUiState = QuickReactionPreviewStates.content,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        QuickReactionScreen(state, onEvent = {}, onBack = {})
    }

    private fun captureAudit(variant: ScreenshotVariant) =
        composeRule.captureScreen(javaClass, variant.goldenName, variant) {
            QuickReactionScreen(QuickReactionPreviewStates.content, onEvent = {}, onBack = {})
        }
}

private const val TALL = "w411dp-h1400dp-xxhdpi"
private const val TAPPED_FRAMES = 8
private const val MIDWAY_FRAMES = 42
