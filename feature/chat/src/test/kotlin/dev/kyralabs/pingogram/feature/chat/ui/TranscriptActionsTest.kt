package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.testing.assertAccessible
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
 * Where the label and the buttons under a transcript stand (`docs/DESIGN_SYSTEM.md` §6 "Voice message transcription"):
 * beside each other where they fit on one line, else on lines of their own, and no label breaks inside a word.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TranscriptActionsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun setScreen(
        state: ChatUiState,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    ChatScreen(state = state, onEvent = {}, onBack = {})
                }
            }
        }
    }

    @Test
    fun `the label stays beside Hide text where it fits on one line`() {
        setScreen(TranscriptionPreviewData.roundVideos)

        val label = labels().single()
        assertEquals(1, label.lines.size)
        assertTrue(label.isBeside(hideButtons().single()))
    }

    @Test
    fun `a long automatic text has its label above both buttons, side by side`() {
        setScreen(TranscriptionPreviewData.longAutomatic)

        assertRows { label, hide, more ->
            assertEquals(1, label.lines.size)
            assertTrue(label.isAbove(hide))
            assertTrue(hide.isBeside(more))
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `with large text Show more goes under Hide text and keeps its arrow`() {
        setScreen(TranscriptionPreviewData.longAutomatic)

        assertRows { label, hide, more ->
            assertTrue(label.isAbove(hide))
            assertTrue(hide.isAbove(more))
        }
        composeRule.assertAccessible()
    }

    @Test
    fun `a long text whose language can be chosen has both buttons side by side`() {
        setScreen(TranscriptionPreviewData.longLanguages)

        assertRows { label, hide, more ->
            assertTrue(label.isAbove(hide))
            assertTrue(hide.isBeside(more))
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `with large text and a language Show more goes under Hide text and keeps its arrow`() {
        setScreen(TranscriptionPreviewData.longLanguages)

        assertRows { label, hide, more ->
            assertTrue(label.isAbove(hide))
            assertTrue(hide.isAbove(more))
        }
        composeRule.assertAccessible()
    }

    @Test
    fun `right to left the buttons stand at the left, Show more last`() {
        setScreen(TranscriptionPreviewData.longAutomatic, LayoutDirection.Rtl)

        assertRows { label, hide, more ->
            assertTrue(label.isAbove(hide))
            assertTrue(hide.isBeside(more))
            assertTrue(more.bounds.right <= hide.bounds.left)
        }
        assertStartsWithText(labels())
    }

    @Test
    fun `right to left the language's button starts where the text starts`() {
        setScreen(TranscriptionPreviewData.longLanguages, LayoutDirection.Rtl)

        assertStartsWithText(parts("English (India)", isButton = true))
    }

    @Test
    @Config(fontScale = 2f)
    fun `right to left with large text the lines are the same`() {
        setScreen(TranscriptionPreviewData.longAutomatic, LayoutDirection.Rtl)

        assertRows { label, hide, more ->
            assertTrue(label.isAbove(hide))
            assertTrue(hide.isAbove(more))
        }
        assertStartsWithText(labels())
    }

    @Test
    @Config(qualifiers = "pt-rBR-$COMPACT")
    fun `longer labels of another language break nowhere inside a word`() {
        setScreen(TranscriptionPreviewData.longAutomatic)
        assertRows { label, hide, _ -> assertTrue(label.isAbove(hide)) }
    }

    @Test
    @Config(qualifiers = "ta-$COMPACT", fontScale = 2f)
    fun `labels wider than the bubble break between words, with large text`() {
        setScreen(TranscriptionPreviewData.longAutomatic)
        assertRows { label, hide, more ->
            assertTrue(label.isAbove(hide))
            assertTrue(hide.isAbove(more))
        }
    }

    /** Checks the rows of both messages: no label breaks inside a word, "Show more" keeps its arrow, and [check]. */
    private fun assertRows(check: (label: Part, hide: Part, more: Part) -> Unit) {
        val labels = labels()
        val hide = hideButtons()
        val more = parts(R.string.transcription_show_more, isButton = true)
        assertEquals(listOf(2, 2, 2), listOf(labels.size, hide.size, more.size))
        (labels + hide + more).forEach { assertTrue("${it.lines}", it.breaksBetweenWords) }
        more.forEach { assertTrue("no room for the arrow", it.roomAfterText >= ARROW_DP * composeRule.density.density) }
        labels.indices.forEach { check(labels[it], hide[it], more[it]) }
    }

    /** Checks that, right to left, each of [parts] has its right edge where the transcript above it has its own. */
    private fun assertStartsWithText(parts: List<Part>) {
        val texts = parts("Okay so here", isButton = false)
        assertEquals(listOf(2, 2), listOf(texts.size, parts.size))
        parts.indices.forEach { assertEquals(texts[it].bounds.right, parts[it].bounds.right, 1f) }
    }

    private fun labels() = parts(R.string.transcription_automatic, isButton = false)

    private fun hideButtons() = parts(R.string.transcription_hide, isButton = true)

    /** The parts that say [text], from the top; of a button its container's bounds. */
    private fun parts(
        text: Int,
        isButton: Boolean,
    ) = parts(RuntimeEnvironment.getApplication().getString(text), isButton)

    private fun parts(
        text: String,
        isButton: Boolean,
    ): List<Part> {
        val says = hasText(text, substring = true)
        val matcher: SemanticsMatcher = if (isButton) says and hasAnyAncestor(hasClickAction()) else says
        return composeRule
            .onAllNodes(matcher, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                Part(layouts.single(), node.bounds, if (isButton) checkNotNull(node.parent).bounds else node.bounds)
            }.sortedBy { it.bounds.top }
    }

    private val SemanticsNode.bounds get() = Rect(positionInRoot, size.toSize())

    private class Part(
        layout: TextLayoutResult,
        private val text: Rect,
        val bounds: Rect,
    ) {
        val lines =
            List(
                layout.lineCount,
            ) {
                layout.layoutInput.text.text
                    .substring(layout.getLineStart(it), layout.getLineEnd(it))
            }

        val breaksBetweenWords get() = lines.dropLast(1).all { it.last().isWhitespace() }

        /** What the button has beside its text at both ends together. */
        val roomAfterText get() = bounds.width - text.width

        fun isBeside(other: Part) = bounds.center.y in other.bounds.top..other.bounds.bottom

        fun isAbove(other: Part) = bounds.bottom <= other.bounds.top
    }

    private companion object {
        /** A button's padding at both ends, its icon and the space before it. */
        const val ARROW_DP = 16 + 18 + 8 + 16
    }
}
