package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.OnWallpaper
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.WARM_FILL
import dev.kyralabs.pingogram.feature.chat.ui.bot.ComposerBotButton
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SendAsPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the attach menu open inside the composer's bar (`docs/DESIGN_SYSTEM.md` §6 "Attach menu") on a phone
 * 360 dp wide, with all seven options: alone, and where the bar is fullest, under the strip of a reply in a group with
 * a bot, sending as a channel. Each in light, dark, AMOLED, high contrast, right to left, at 200% font, where the
 * options scroll, and over a wallpaper that colors the chat, light and dark; alone also in landscape and in half a
 * split screen, under the top bar, and in landscape at 200% font scrolled to the end, where the fade at the top edge
 * keeps to the bar's round corners.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = SMALL_PHONE)
class AttachMenuScreenshotTest(
    private val bar: String,
) {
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
    fun wallpaper() = capture(ScreenshotVariant.Light, "wallpaper", WARM_FILL)

    @Test
    fun wallpaperDark() = capture(ScreenshotVariant.Dark, "wallpaperDark", WARM_FILL)

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun landscape() {
        assumeTrue(bar == ALONE)
        capture(ScreenshotVariant.Light, "landscape")
    }

    @Test
    @Config(qualifiers = SPLIT_SCREEN)
    fun splitScreen() {
        assumeTrue(bar == ALONE)
        capture(ScreenshotVariant.Light, "splitScreen")
    }

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = FONT_SCALE_200)
    fun landscapeScrolled() {
        assumeTrue(bar == ALONE)
        capture(ScreenshotVariant.Light, "landscapeScrolled", WARM_FILL, scrollTo = "Checklist")
    }

    @Test
    @Config(qualifiers = LANDSCAPE, fontScale = FONT_SCALE_200)
    fun landscapeScrolledDark() {
        assumeTrue(bar == ALONE)
        capture(ScreenshotVariant.Dark, "landscapeScrolledDark", WARM_FILL, scrollTo = "Checklist")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        wallpaper: Wallpaper? = null,
        scrollTo: String? = null,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                OnWallpaper(wallpaper) { ChatScreen(state = BARS.getValue(bar), onEvent = {}, onBack = {}) }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Attach").performClick()
        composeRule.waitForIdle()
        scrollTo?.let { composeRule.onNodeWithContentDescription(it).performScrollTo() }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, "$bar.$name"))
    }

    companion object {
        private const val ALONE = "alone"

        private val BARS: Map<String, ChatUiState> =
            mapOf(
                ALONE to ChatPreviewData.privateChat.withEveryOption(),
                "reply" to
                    SendAsPreviewData.groupChat.withEveryOption {
                        val bar = (ChatPreviewData.replying.composer as ComposerUiState.Available).bar
                        it.copy(bar = bar, bot = ComposerBotButton.Commands)
                    },
            )

        private fun ChatUiState.withEveryOption(
            change: (ComposerUiState.Available) -> ComposerUiState.Available = { it },
        ): ChatUiState {
            val composer = composer as ComposerUiState.Available
            return copy(composer = change(composer.copy(attachOptions = AttachOption.entries.toImmutableList())))
        }

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun bars(): List<Array<Any>> = BARS.keys.map { arrayOf(it) }
    }
}

/** A small phone's width, and only as tall as the menu and a few messages need. */
private const val SMALL_PHONE = "w360dp-h560dp-xxhdpi"

/** A small phone on its side. */
private const val LANDSCAPE = "w640dp-h320dp-land-xxhdpi"

/** Half of a phone's screen. */
private const val SPLIT_SCREEN = "w411dp-h340dp-xxhdpi"
