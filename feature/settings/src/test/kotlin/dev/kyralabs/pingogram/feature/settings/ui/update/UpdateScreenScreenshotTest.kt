package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Update page: an update that can be had, on its way and ready, what stops it, and none. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class UpdateScreenScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun availableLight() = capture("availableLight", previewState(UpdateStep.Available))

    @Test
    fun availableDark() = capture("availableDark", previewState(UpdateStep.Available), ThemeMode.Dark)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun availableFontScale200() = capture("availableFontScale200", previewState(UpdateStep.Available))

    @Test
    fun downloadingLight() = capture("downloadingLight", previewState(UpdateStep.Downloading(PREVIEW_BYTES)))

    @Test
    fun downloadingDark() =
        capture("downloadingDark", previewState(UpdateStep.Downloading(PREVIEW_BYTES)), ThemeMode.Dark)

    @Test
    fun readyLight() = capture("readyLight", previewState(UpdateStep.Ready(isInCall = false)))

    @Test
    fun readyDark() = capture("readyDark", previewState(UpdateStep.Ready(isInCall = false)), ThemeMode.Dark)

    @Test
    fun notAllowedLight() = capture("notAllowedLight", previewState(UpdateStep.NotAllowed))

    @Test
    fun upToDateLight() = capture("upToDateLight", previewUpToDate)

    @Test
    fun noConnectionLight() =
        capture("noConnectionLight", previewState(UpdateStep.Failed(UpdateProblem.NoConnection, PREVIEW_BYTES)))

    private fun capture(
        name: String,
        state: UpdateUiState,
        themeMode: ThemeMode = ThemeMode.Light,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        UpdateScreen(state = state, onEvent = {}, onAllowInstalls = {}, onBack = {})
    }
}
