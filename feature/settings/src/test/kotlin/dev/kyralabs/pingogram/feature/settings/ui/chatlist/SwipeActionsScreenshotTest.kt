package dev.kyralabs.pingogram.feature.settings.ui.chatlist

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.MEDIUM
import dev.kyralabs.pingogram.feature.settings.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import dev.kyralabs.pingogram.feature.settings.ui.settingsRowContainerColor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Swipe actions page, light and dark, in AMOLED black, high contrast, right to left, a 700 dp window and at twice
 * the font size (`docs/DESIGN_SYSTEM.md` §12), with other actions chosen, and loading; its demos midway through a pick,
 * and at rest for every action.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TALL)
class SwipeActionsScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light)

    @Test
    fun dark() = capture("dark", ThemeMode.Dark)

    @Test
    fun changedLight() = capture("changedLight", ThemeMode.Light, SwipeActionsPreviewStates.changed)

    @Test
    fun changesFolderLight() = capture("changesFolderLight", ThemeMode.Light, SwipeActionsPreviewStates.changesFolder)

    @Test
    @Config(qualifiers = COMPACT)
    fun loadingLight() = capture("loadingLight", ThemeMode.Light, SwipeActionsPreviewStates.loading)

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
    @Config(qualifiers = "w411dp-h2600dp-xxhdpi", fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200", ThemeMode.Light)

    /** On their way after a pick: a row sliding out over "Pin", and the other making its little move for "Nothing". */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun pickedMidwayLight() {
        var state by mutableStateOf(SwipeActionsPreviewStates.content)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                SwipeActionsScreen(state, onEvent = {}, onBack = {})
            }
        }
        composeRule.waitForIdle()
        state = SwipeActionsPreviewStates.changed
        repeat(MIDWAY_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.pickedMidwayLight.png")
    }

    /** What every action shows at rest, on both sides. */
    @Test
    @Config(qualifiers = ACTIONS)
    fun actionsLight() = captureActions("actionsLight", ThemeMode.Light)

    @Test
    @Config(qualifiers = ACTIONS)
    fun actionsDark() = captureActions("actionsDark", ThemeMode.Dark)

    private fun captureActions(
        name: String,
        themeMode: ThemeMode,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        Column(
            Modifier.fillMaxSize().background(settingsRowContainerColor()).padding(MaterialTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            for (action in SwipeAction.entries) {
                SwipeActionDemo(SwipeSide.End, action, enabled = true)
                SwipeActionDemo(SwipeSide.Start, action, enabled = true)
            }
        }
    }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        state: SwipeActionsUiState = SwipeActionsPreviewStates.content,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        SwipeActionsScreen(state, onEvent = {}, onBack = {})
    }

    private fun captureAudit(variant: ScreenshotVariant) =
        composeRule.captureScreen(javaClass, variant.goldenName, variant) {
            SwipeActionsScreen(SwipeActionsPreviewStates.content, onEvent = {}, onBack = {})
        }
}

private const val TALL = "w411dp-h1400dp-xxhdpi"
private const val ACTIONS = "w411dp-h990dp-xxhdpi"

/** Into a pick: the row is back and halfway out again. */
private const val MIDWAY_FRAMES = 22
