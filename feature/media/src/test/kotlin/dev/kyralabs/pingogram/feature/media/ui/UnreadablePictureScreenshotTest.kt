package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Golden of a damaged photo. The viewer is dark in either theme. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class UnreadablePictureScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        state: MediaViewerUiState,
        name: String,
    ) {
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                DamagedPictures { MediaViewerScreen(state = state, onEvent = {}, onBack = {}) }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    @Test
    fun photo() = capture(photoAt(folder.newFile()), "photo")
}
