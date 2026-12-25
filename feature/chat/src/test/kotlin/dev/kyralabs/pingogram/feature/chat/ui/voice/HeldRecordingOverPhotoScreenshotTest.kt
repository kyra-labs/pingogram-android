package dev.kyralabs.pingogram.feature.chat.ui.voice

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.createBitmap
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.ui.theme.WallpaperColorsTheme
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.core.ui.wallpaper.ConversationWallpaper
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.LocalConversationWallpaper
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of a held recording where the newest messages are busy photos, over a wallpaper whose colors the chat takes:
 * "Slide to cancel" and the lock lie over them and stay readable. Light and dark.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class HeldRecordingOverPhotoScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @OptIn(ExperimentalRoborazziApi::class, ExperimentalCoilApi::class)
    private fun capture(variant: ScreenshotVariant) {
        val recording = VoiceRecordingUiState(meter = previewMeter())
        composeRule.setContent {
            ScreenshotTheme(variant) {
                val wallpaper = ConversationWallpaper(account = AccountWallpapers(light = WARM_FILL, dark = WARM_FILL))
                CompositionLocalProvider(
                    LocalConversationWallpaper provides wallpaper,
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { stripes().asImage() },
                ) {
                    WallpaperColorsTheme(wallpaper.forTheme(isDarkTheme()).seed, dispatcher = Dispatchers.Unconfined) {
                        ChatScreen(
                            state = ChatPreviewData.mediaPhotos,
                            onEvent = {},
                            onBack = {},
                            recording = recording,
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, variant.goldenName))
    }

    /** The hardest photo to read text on: slanted stripes in black, white and strong colors, about as wide as a letter. */
    private fun stripes(): Bitmap =
        createBitmap(PHOTO_SIZE, PHOTO_SIZE).apply {
            val pixels = IntArray(PHOTO_SIZE * PHOTO_SIZE)
            for (i in pixels.indices) {
                val along = i % PHOTO_SIZE + i / PHOTO_SIZE
                pixels[i] = STRIPES[along / STRIPE_WIDTH % STRIPES.size].toArgb()
            }
            setPixels(pixels, 0, PHOTO_SIZE, 0, 0, PHOTO_SIZE, PHOTO_SIZE)
        }

    private companion object {
        val WARM_FILL = Wallpaper.Fill(1, persistentListOf(0xB4744B, 0xE8C9A0), rotationDegrees = 45)
        const val SETTLED_MILLIS = 2_000L
        const val PHOTO_SIZE = 600
        const val STRIPE_WIDTH = 15
        val STRIPES = listOf(Color.Black, Color.White, Color.Red, Color.White, Color.Black, Color.Yellow, Color.Blue)
    }
}
