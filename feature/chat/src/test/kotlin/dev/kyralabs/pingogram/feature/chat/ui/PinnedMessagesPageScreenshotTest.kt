package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.WallpaperColorsTheme
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPagePreviewStates
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageUiState
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationWallpaper
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.LocalConversationWallpaper
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the pinned messages page (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page") on a compact phone, light
 * and dark, and on an expanded window: the conversation's top bar over the newest pins of a beta group from the bottom
 * up, as the conversation's bubbles under their days (a formatted text, a file, a link preview); loading, none, none
 * the search finds and an error. Brand colors, and over a Telegram wallpaper in its colors as the conversation shows
 * it (`docs/adr/0041-chat-colors-from-the-wallpaper.md`): blurred behind the top bar, around the rounded sheet.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedMessagesPageScreenshotTest(
    private val stateName: String,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() {
        assumeTrue(stateName == "content")
        capture("dark", ThemeMode.Dark)
    }

    @Test
    @Config(qualifiers = EXPANDED)
    fun expanded() {
        assumeTrue(stateName == "content")
        capture("expanded", ThemeMode.Light)
    }

    /** At 200% font scale (`REQUIREMENTS.md` §6.3): the bubbles grow and never clip. */
    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() {
        assumeTrue(stateName == "content")
        capture("fontScale200", ThemeMode.Light)
    }

    @Test
    fun wallpaper() {
        assumeTrue(stateName == "content")
        capture("warmFill", ThemeMode.Light, ConversationWallpaper(AccountWallpapers(WARM_FILL, WARM_FILL)))
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: String,
        themeMode: ThemeMode,
        wallpaper: ConversationWallpaper? = null,
    ) {
        val state = STATES.getValue(stateName)
        composeRule.setContent {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                if (wallpaper == null) {
                    PinnedMessagesScreen(state = state, onEvent = {}, onBack = {})
                } else {
                    CompositionLocalProvider(LocalConversationWallpaper provides wallpaper) {
                        val seed = wallpaper.forTheme(isDarkTheme()).seed
                        WallpaperColorsTheme(seed, dispatcher = Dispatchers.Unconfined) {
                            PinnedMessagesScreen(state = state, onEvent = {}, onBack = {})
                        }
                    }
                }
            }
        }
        if (wallpaper != null) composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, "$stateName.$variant"))
    }

    companion object {
        private val WARM_FILL = Wallpaper.Fill(1, persistentListOf(0xB4744B, 0xE8C9A0), rotationDegrees = 45)
        private const val SETTLED_MILLIS = 2_000L
        private val NAMES = listOf("content", "loading", "empty", "noneFound", "error")

        val STATES: Map<String, PinnedPageUiState> = NAMES.zip(PinnedPagePreviewStates().values.toList()).toMap()

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun states(): List<Array<Any>> = STATES.keys.map { arrayOf(it) }
    }
}
