package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.component.LoadingIndicatorDelay
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chats.ui.goldenPath
import dev.kyralabs.pingogram.feature.chats.ui.preview.DownloadsPreviewStates
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Downloads page (`docs/DESIGN_SYSTEM.md` §6 "Downloads"): its files downloading light and dark, in AMOLED black,
 * right to left and at twice the font size, those downloaded, and the loading, empty and error states (§12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class DownloadsScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun downloadingLight() = capture("downloadingLight", ScreenshotVariant.Light)

    @Test
    fun downloadingDark() = capture("downloadingDark", ScreenshotVariant.Dark)

    @Test
    fun downloadingAmoled() = capture("downloadingAmoled", ScreenshotVariant.Amoled)

    @Test
    fun downloadingRtl() = capture("downloadingRtl", ScreenshotVariant.Rtl)

    @Test
    @Config(qualifiers = "w411dp-h1200dp-xxhdpi", fontScale = FONT_SCALE_200)
    fun downloadingFontScale200() = capture("downloadingFontScale200", ScreenshotVariant.Light)

    @Test
    fun downloadedLight() = capture("downloadedLight", ScreenshotVariant.Light, DownloadsPreviewStates.downloaded)

    @Test
    fun loadingLight() = capture("loadingLight", ScreenshotVariant.Light, DownloadsUiState())

    @Test
    fun emptyLight() = capture("emptyLight", ScreenshotVariant.Light, DownloadsUiState(list = DownloadsList.Empty))

    @Test
    fun failedDark() =
        capture(
            "failedDark",
            ScreenshotVariant.Dark,
            DownloadsUiState(list = DownloadsList.Failed(DomainError.Network)),
        )

    @Test
    fun deleteDialogLight() = capture("deleteDialogLight", ScreenshotVariant.Light, deleting)

    @Test
    fun clearDialogDark() = capture("clearDialogDark", ScreenshotVariant.Dark, clearing)

    @Test
    fun selectingLight() = capture("selectingLight", ScreenshotVariant.Light, DownloadsPreviewStates.selecting)

    @Test
    fun selectingDark() = capture("selectingDark", ScreenshotVariant.Dark, DownloadsPreviewStates.selecting)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        variant: ScreenshotVariant,
        state: DownloadsUiState = DownloadsPreviewStates.downloading,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) { DownloadsScreen(state = state, onEvent = {}, onBack = {}) }
        }
        composeRule.waitForIdle()
        // Loading shows its indicator once it takes a moment; the golden shows it then.
        composeRule.mainClock.advanceTimeBy(LoadingIndicatorDelay.inWholeMilliseconds)
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private val deleting =
        DownloadsPreviewStates.downloaded.copy(
            confirm = DownloadsConfirm.Selected(2, 2_580_000, deleteFromPhone = true),
        )

    private val clearing =
        DownloadsPreviewStates.downloaded.copy(
            confirm = DownloadsConfirm.ClearDownloaded(3, 3_440_000),
        )

    private companion object {
        const val FONT_SCALE_200 = 2f
    }
}
