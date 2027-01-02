package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramSpacing
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.TranscriptionPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Voice message transcription on screen (`docs/DESIGN_SYSTEM.md` §6, board 28): the button, "Show more", "Hide text",
 * "Try again" and the link to the page of speech languages send their events; screen readers hear the transcript in the
 * bubble's description and transcribe through its custom actions; every control has a name and a touch target.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TranscriptionScreenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val allEvents = mutableListOf<ChatEvent>()
    private val haptics = RecordingHaptics()

    /** What transcription was sent; the list's own events (visible messages) are left out. */
    private val events get() = allEvents.filterIsInstance<TranscriptionEvent>()

    private fun setScreen(state: ChatUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    ChatScreen(state = state, onEvent = { allEvents += it }, onBack = {})
                }
            }
        }
    }

    private fun string(
        id: Int,
        vararg args: Any,
    ) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Test
    fun `the button transcribes, and the transcript's text button hides it`() {
        setScreen(TranscriptionPreviewData.transcribing)

        composeRule
            .onAllNodesWithContentDescription(string(R.string.transcription_transcribe), useUnmergedTree = true)[0]
            .performClick()
        assertEquals("the button ticks", listOf(HapticFeedbackType.ToggleOn), haptics.played)
        composeRule.onNodeWithText(string(R.string.transcription_hide), useUnmergedTree = true).performClick()

        assertEquals(listOf(TranscriptionEvent.Transcribe(2), TranscriptionEvent.Hide(3)), events)
    }

    @Test
    fun `a long transcript shows more, a failure tries again, a missing language opens the languages`() {
        setScreen(TranscriptionPreviewData.states)

        composeRule.onNodeWithText(string(R.string.transcription_show_more), useUnmergedTree = true).performClick()
        composeRule.onNodeWithText(string(R.string.transcription_try_again), useUnmergedTree = true).performClick()
        composeRule
            .onNodeWithText(string(R.string.transcription_download_language), useUnmergedTree = true)
            .performClick()

        assertEquals(
            listOf(
                TranscriptionEvent.ShowMore(5),
                TranscriptionEvent.Transcribe(7),
                TranscriptionEvent.OpenLanguages(6),
            ),
            events,
        )
    }

    @Test
    fun `screen readers hear the transcript and transcribe through the bubble's actions`() {
        setScreen(TranscriptionPreviewData.transcribing)

        val transcribed =
            composeRule
                .onNode(hasContentDescription(string(R.string.transcription_a11y_text, ""), substring = true))
                .fetchSemanticsNode()
        val description =
            transcribed.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.joinToString()
                .orEmpty()
        assertTrue(description, description.contains("Reached the station"))

        val working =
            composeRule
                .onAllNodesWithContentDescription(string(R.string.transcription_transcribing), substring = true)
                .fetchSemanticsNodes()
        assertTrue(working.isNotEmpty())
        val actions =
            composeRule
                .onAllNodes(hasContentDescription("6:02 PM", substring = true))
                .fetchSemanticsNodes()
                .flatMap { node -> node.config.getOrNull(SemanticsActions.CustomActions).orEmpty() }
        val transcribe = actions.first { it.label == string(R.string.transcription_transcribe) }
        transcribe.action.invoke()
        assertEquals(listOf(TranscriptionEvent.Transcribe(2)), events)
    }

    @Test
    fun `the language opens those that are ready, and choosing one asks for the text in it`() {
        setScreen(TranscriptionPreviewData.languages)

        composeRule.onNodeWithText("Hindi (India)", useUnmergedTree = true).performClick()
        composeRule.assertAccessible()
        composeRule.onNodeWithText("German (Germany)").performClick()

        assertEquals(listOf(TranscriptionEvent.ChooseLanguage(11, "de-DE")), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
    }

    @Test
    fun `the language a text is in already doesn't tick when it is chosen again`() {
        setScreen(TranscriptionPreviewData.languages)

        composeRule.onNodeWithText("Hindi (India)", useUnmergedTree = true).performClick()
        composeRule.onNode(hasText("Hindi (India)") and isSelected()).performClick()

        assertEquals(listOf(TranscriptionEvent.ChooseLanguage(11, "hi-IN")), events)
        assertEquals(emptyList<Any>(), haptics.played)
    }

    @Test
    fun `screen readers hear the text's language and can ask for another`() {
        setScreen(TranscriptionPreviewData.languages)

        val message =
            composeRule
                .onNode(hasContentDescription(string(R.string.transcription_a11y_text_in, "Hindi (India)", ""), true))
                .fetchSemanticsNode()
        val actions = message.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        val others = listOf("English (India)", "German (Germany)")
        assertEquals(
            others.map { string(R.string.transcription_transcribe_in, it) },
            actions.map { it.label }.filter { it.startsWith(string(R.string.transcription_transcribe_in, "")) },
        )

        actions.first { it.label == string(R.string.transcription_transcribe_in, "English (India)") }.action.invoke()
        assertEquals(listOf(TranscriptionEvent.ChooseLanguage(11, "en-IN")), events)
    }

    @Test
    fun `screen readers hear that the text is made again, and that it failed`() {
        setScreen(TranscriptionPreviewData.languageStates)

        listOf(
            string(R.string.transcription_a11y_transcribing_in, "Hindi (India)"),
            string(R.string.transcription_failed_in, "German (Germany)"),
            string(R.string.transcription_a11y_text, "See you on Saturday then."),
        ).forEach { composeRule.onNode(hasContentDescription(it, substring = true)).assertExists(it) }
        composeRule.assertAccessible()
    }

    @Test
    @Config(fontScale = 2f)
    fun `with large text a round video's time is clear of its length`() {
        setScreen(TranscriptionPreviewData.roundVideos)

        assertTrue(roundVideoTimes().none { time -> roundVideoLengths().any { time.overlaps(it) } })
    }

    @Test
    fun `at normal text size a round video's time stays on its circle, beside its length`() {
        setScreen(TranscriptionPreviewData.roundVideos)

        assertTrue(roundVideoTimes().none { time -> roundVideoLengths().any { time.overlaps(it) } })
        // The circle ends this far below its length.
        val margin = PingogramSpacing().large.value * composeRule.density.density
        assertTrue(roundVideoTimes().all { time -> roundVideoLengths().any { time.top in it.top..it.bottom + margin } })
    }

    private fun roundVideoTimes() = bounds("6:30 AM") + bounds("6:41 PM")

    private fun roundVideoLengths() = bounds("0:12")

    /** Where each [text] on the screen is. */
    private fun bounds(text: String): List<Rect> =
        composeRule
            .onAllNodesWithText(text, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { Rect(it.positionInRoot, it.size.toSize()) }
            .also { assertTrue(text, it.isNotEmpty()) }

    @Test
    fun `every control of the transcripts has a name and a touch target`() {
        setScreen(TranscriptionPreviewData.states)
        composeRule.assertAccessible()
    }

    @Test
    fun `every control of round video messages has a name and a touch target`() {
        setScreen(TranscriptionPreviewData.roundVideos)
        composeRule.assertAccessible()
    }
}
