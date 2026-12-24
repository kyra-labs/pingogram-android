package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.warmChatWallpapers
import dev.kyralabs.pingogram.core.ui.wallpaper.ChatColorsTheme
import dev.kyralabs.pingogram.core.ui.wallpaper.LocalChatWallpapers
import dev.kyralabs.pingogram.feature.profile.chatinfo.preview.ChatInfoPreviewData
import dev.kyralabs.pingogram.feature.profile.ui.COMPACT
import dev.kyralabs.pingogram.feature.profile.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.profile.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.profile.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.profile.ui.SharedMediaActions
import dev.kyralabs.pingogram.feature.profile.ui.SharedMediaUiState
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the info page of a group with a warm wallpaper, in its colors
 * (`docs/adr/0041-chat-colors-from-the-wallpaper.md` §2), in light, dark, AMOLED black and high contrast; and of a
 * channel that chose a profile color, which stays in the header.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatInfoWallpaperColorsScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun groupLight() = capture("groupLight", ScreenshotVariant.Light)

    @Test
    fun groupDark() = capture("groupDark", ScreenshotVariant.Dark)

    @Test
    fun groupAmoled() = capture("groupAmoled", ScreenshotVariant.Amoled)

    @Test
    fun groupHighContrast() = capture("groupHighContrast", ScreenshotVariant.HighContrast)

    @Test
    fun channelColorLight() = captureChannel("channelColorLight", ScreenshotVariant.Light)

    @Test
    fun channelColorDark() = captureChannel("channelColorDark", ScreenshotVariant.Dark)

    private fun captureChannel(
        name: String,
        variant: ScreenshotVariant,
    ) = capture(name, variant, ChatInfoPreviewData.channelWithColor, ProfilePreviewData.emptyMedia)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        variant: ScreenshotVariant,
        state: ChatInfoUiState = ChatInfoPreviewData.group,
        media: SharedMediaUiState = ProfilePreviewData.media,
    ) {
        // The test activity's title bar is not the app's.
        composeRule.runOnUiThread { composeRule.activity.actionBar?.hide() }
        var app: Color? = null
        var page: Color? = null
        composeRule.setContent {
            ScreenshotTheme(variant) {
                app = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(LocalChatWallpapers provides warmChatWallpapers(CHAT)) {
                    ChatColorsTheme(CHAT) {
                        page = MaterialTheme.colorScheme.primary
                        ChatInfoScreen(
                            state = state,
                            media = media,
                            onEvent = {},
                            onMediaEvent = {},
                            onBack = {},
                            mediaActions = SharedMediaActions({ _, _ -> }, { _, _ -> }, {}),
                        )
                    }
                }
            }
        }
        // The scheme is made off the main thread, then shows.
        composeRule.waitUntil { page != app }
        composeRule.waitForIdle()
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.$name.png")
    }

    private companion object {
        const val CHAT = -1_000_000_000_006L
    }
}
