package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.warmChatWallpapers
import dev.kyralabs.pingogram.core.ui.wallpaper.LocalChatWallpapers
import dev.kyralabs.pingogram.core.ui.wallpaper.PersonColorsTheme
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the profile of a person whose private chat has a warm wallpaper, in its colors
 * (`docs/adr/0041-chat-colors-from-the-wallpaper.md` §2), in light, dark, AMOLED black and high contrast; and of one
 * who chose a profile color, which stays in the header.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfileWallpaperColorsScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val content = ProfilePreviewData.content
    private val withProfileColor = content.copy(header = content.header.copy(profileColor = 7))

    @Test
    fun light() = capture("light", ScreenshotVariant.Light)

    @Test
    fun dark() = capture("dark", ScreenshotVariant.Dark)

    @Test
    fun amoled() = capture("amoled", ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = capture("highContrast", ScreenshotVariant.HighContrast)

    @Test
    fun profileColorLight() = capture("profileColorLight", ScreenshotVariant.Light, withProfileColor)

    @Test
    fun profileColorDark() = capture("profileColorDark", ScreenshotVariant.Dark, withProfileColor)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        variant: ScreenshotVariant,
        state: ProfileUiState = content,
    ) {
        // The test activity's title bar is not the app's.
        composeRule.runOnUiThread { composeRule.activity.actionBar?.hide() }
        var app: Color? = null
        var page: Color? = null
        composeRule.setContent {
            ScreenshotTheme(variant) {
                app = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(LocalChatWallpapers provides warmChatWallpapers(content.header.userId)) {
                    PersonColorsTheme(content.header.userId) {
                        page = MaterialTheme.colorScheme.primary
                        ProfileScreen(
                            gridState = rememberLazyGridState(),
                            state = state,
                            media = ProfilePreviewData.media,
                            onEvent = {},
                            onMediaEvent = {},
                            onBack = {},
                            mediaActions = SharedMediaActions({ _, _ -> }, { _, _ -> }, {}),
                            onEditContact = {},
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
}
