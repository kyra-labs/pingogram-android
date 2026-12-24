package dev.kyralabs.pingogram.feature.contacts.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.warmChatWallpapers
import dev.kyralabs.pingogram.core.ui.wallpaper.LocalChatWallpapers
import dev.kyralabs.pingogram.core.ui.wallpaper.PersonColorsTheme
import dev.kyralabs.pingogram.feature.contacts.ui.preview.EditContactPreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Goldens of the contact editor of a person whose private chat has a warm wallpaper, in its colors
 * (`docs/adr/0041-chat-colors-from-the-wallpaper.md` §2), in light, dark, AMOLED black and high contrast.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class EditContactWallpaperColorsScreenshotTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ScreenshotVariant.Light)

    @Test
    fun dark() = capture("dark", ScreenshotVariant.Dark)

    @Test
    fun amoled() = capture("amoled", ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = capture("highContrast", ScreenshotVariant.HighContrast)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        variant: ScreenshotVariant,
    ) {
        // The test activity's title bar is not the app's.
        composeRule.runOnUiThread { composeRule.activity.actionBar?.hide() }
        var app: Color? = null
        var page: Color? = null
        composeRule.setContent {
            ScreenshotTheme(variant) {
                app = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(LocalChatWallpapers provides warmChatWallpapers(ADA)) {
                    PersonColorsTheme(ADA) {
                        page = MaterialTheme.colorScheme.primary
                        EditContactScreen(state = EditContactPreviewData.contact, onEvent = {}, onBack = {})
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
        const val ADA = 42L
    }
}
