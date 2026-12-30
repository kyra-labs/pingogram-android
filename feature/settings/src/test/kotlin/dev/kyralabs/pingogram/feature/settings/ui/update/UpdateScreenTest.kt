package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Update page's one action in every state, and what a screen reader hears of it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class UpdateScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(previewState(UpdateStep.Available))
    private val events = mutableListOf<UpdateEvent>()
    private var allowInstalls = 0

    private fun setScreen() =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                UpdateScreen(state, onEvent = { events += it }, onAllowInstalls = { allowInstalls++ }, onBack = {})
            }
        }

    private fun show(state: UpdateUiState) {
        composeRule.runOnIdle { this.state = state }
        composeRule.waitForIdle()
    }

    private fun header(title: String) = composeRule.onNode(hasText(title, substring = true) and isHeading())

    private fun SemanticsNodeInteraction.assertSaidPolitely() =
        assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))

    private fun SemanticsNodeInteraction.assertSilent() =
        assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))

    private fun tap(label: String) = composeRule.onNodeWithText(label).assertIsEnabled().performClick()

    @Test
    fun `each state offers the one action that counts`() {
        setScreen()
        tap("Download")
        show(previewState(UpdateStep.Ready(isInCall = false)))
        tap("Install")
        show(previewState(UpdateStep.NotAllowed))
        tap("Open Android's settings")
        show(previewState(UpdateStep.Failed(UpdateProblem.NoRoom, 0)))
        composeRule.onNodeWithText("about 109 MB", substring = true).assertIsDisplayed()
        tap("Try again")
        show(previewState(UpdateStep.Failed(UpdateProblem.NotInstalled, 0)))
        tap("Open the installer")
        show(previewUpToDate)
        tap("Check now")
        show(previewUpToDate.copy(content = UpdateContent.CheckFailed(isConnectionLost = false)))
        tap("Try again")

        assertEquals(
            listOf(
                UpdateEvent.Download,
                UpdateEvent.Install,
                UpdateEvent.Download,
                UpdateEvent.OpenInstaller,
                UpdateEvent.Check,
                UpdateEvent.Check,
            ),
            events,
        )
        assertEquals(1, allowInstalls)
    }

    @Test
    fun `a download tells how far it is, and can be cancelled`() {
        state = previewState(UpdateStep.Downloading(PREVIEW_BYTES))
        setScreen()

        val progress = PREVIEW_BYTES.toFloat() / previewUpdate.file.size
        composeRule
            .onNode(hasText("Downloading"))
            .assert(hasText("31 of 54 MB"))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(progress, 0f..1f),
                ),
            )
        composeRule.onNodeWithContentDescription("Cancel download").performClick()
        assertEquals(listOf<UpdateEvent>(UpdateEvent.CancelDownload), events)

        show(previewState(UpdateStep.Waiting(PREVIEW_BYTES)))
        composeRule.onNodeWithText("Waiting for a connection").assertIsDisplayed()
    }

    @Test
    fun `it says politely what a check found, each time`() {
        state = previewUpToDate.copy(content = UpdateContent.Checking)
        setScreen()
        header("Checking").assertSilent()

        show(previewUpToDate)
        header("You're up to date").assertSaidPolitely()
        show(previewUpToDate.copy(content = UpdateContent.Checking))
        header("Checking").assertSilent()
        show(previewState(UpdateStep.Available))
        header("2.10.0").assertSaidPolitely()
    }

    @Test
    fun `it does not repeat the version after a cancelled download`() {
        setScreen()
        header("2.10.0").assertSaidPolitely()

        show(previewState(UpdateStep.Downloading(PREVIEW_BYTES)))
        header("2.10.0").assertSilent()
        show(previewState(UpdateStep.Available))
        header("2.10.0").assertSilent()
    }

    @Test
    fun `it says politely that the update can be installed, and nothing while it downloads`() {
        state = previewState(UpdateStep.Downloading(PREVIEW_BYTES))
        setScreen()
        header("2.10.0").assertSilent()
        show(previewState(UpdateStep.Waiting(PREVIEW_BYTES)))
        header("2.10.0").assertSilent()

        show(previewState(UpdateStep.Ready(isInCall = false)))

        header("2.10.0").assertSaidPolitely()
        composeRule.onNodeWithContentDescription("Ready to install", substring = true).assertExists()
    }

    @Test
    fun `it says politely that Android wants its permission first, and nothing while it downloads`() {
        state = previewState(UpdateStep.Downloading(PREVIEW_BYTES))
        setScreen()
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertCountEquals(0)

        show(previewState(UpdateStep.NotAllowed))

        composeRule
            .onNodeWithText("Allow updates once")
            .assert(hasText("Android asks you to let Pingogram install apps", substring = true))
            .assertSaidPolitely()
        header("2.10.0").assertSilent()
    }

    @Test
    fun `in a call Install is off and says why`() {
        state = previewState(UpdateStep.Ready(isInCall = true))
        setScreen()

        composeRule.onNodeWithText("Install").assertIsNotEnabled()
        composeRule.onNodeWithText("Installing would end your call. Hang up first.").assertIsDisplayed()
    }

    @Test
    fun `up to date it has the switch, the release notes and what GitHub sees`() {
        state = previewUpToDate
        setScreen()

        composeRule.onNodeWithText("Version 2.10.0 · Checked today, 9:41 AM", substring = true).assertExists()
        composeRule.onNodeWithText("Check for updates").performClick()
        composeRule.onNodeWithText("What's new in 2.10.0").performScrollTo().performClick()
        assertEquals(listOf(UpdateEvent.SetChecksDaily(false), UpdateEvent.OpenReleaseNotes), events)
        composeRule.onNodeWithText("GitHub sees your IP address", substring = true).assertExists()
        composeRule.onNodeWithText("don't go through your proxy", substring = true).assertDoesNotExist()

        show(previewUpToDate.copy(isProxyOn = true))
        composeRule.onNodeWithText("don't go through your proxy", substring = true).assertExists()
    }

    @Test
    fun `the page is accessible`() {
        state = previewState(UpdateStep.Downloading(PREVIEW_BYTES))
        setScreen()
        composeRule.assertAccessible()
    }
}
