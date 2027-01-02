package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.feature.chat.ui.preview.TranscriptionPreviewData
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of voice message transcription (`docs/DESIGN_SYSTEM.md` §6, the owner's board 28, `docs/TESTING.md`) on a
 * compact phone, light and dark: the Transcribe button, a transcript with "On this phone" and one being made; a long
 * transcript cut with "Show more", no language ready and a failure, also right to left, at 200% and in
 * AMOLED and high contrast; and round video messages, one transcribed automatically. Brand colors.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TranscriptionScreenshotTest(
    private val stateName: String,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun amoled() {
        assumeTrue(stateName == "states")
        capture(ScreenshotVariant.Amoled)
    }

    @Test
    fun highContrast() {
        assumeTrue(stateName == "states")
        capture(ScreenshotVariant.HighContrast)
    }

    @Test
    fun rtl() {
        assumeTrue(stateName in setOf("states", "roundVideos", "languages", "longAutomatic"))
        capture(ScreenshotVariant.Rtl)
    }

    /**
     * At 200% font scale (`REQUIREMENTS.md` §6.3): the long transcript cuts later, a round video's time is clear of its
     * length and nothing clips.
     */
    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() {
        capture(ScreenshotVariant.Light, "fontScale200")
    }

    /** The menu of the ready languages, open on the received message. */
    @Test
    fun menuLight() = captureMenu(ScreenshotVariant.Light, "menu.light")

    @Test
    fun menuDark() = captureMenu(ScreenshotVariant.Dark, "menu.dark")

    private fun captureMenu(
        variant: ScreenshotVariant,
        name: String,
    ) {
        assumeTrue(stateName == "languages")
        capture(variant, name) {
            composeRule.onNodeWithText("Hindi (India)", useUnmergedTree = true).performClick()
        }
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        before: () -> Unit = {},
    ) {
        val state = STATES.getValue(stateName)
        composeRule.setContent { ScreenshotTheme(variant) { ChatScreen(state = state, onEvent = {}, onBack = {}) } }
        composeRule.waitForIdle()
        before()
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, "$stateName.$name"))
    }

    companion object {
        val STATES: Map<String, ChatUiState> =
            mapOf(
                "transcribing" to TranscriptionPreviewData.transcribing,
                "states" to TranscriptionPreviewData.states,
                "roundVideos" to TranscriptionPreviewData.roundVideos,
                "languages" to TranscriptionPreviewData.languages,
                "languageStates" to TranscriptionPreviewData.languageStates,
                "languageVideo" to TranscriptionPreviewData.languageVideo,
                "longAutomatic" to TranscriptionPreviewData.longAutomatic,
                "longLanguages" to TranscriptionPreviewData.longLanguages,
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun states(): List<Array<Any>> = STATES.keys.map { arrayOf(it) }
    }
}
