package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverEntering
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTab
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTabs
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTabsUiState
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Saved Messages' tabs with a full page of topics (`docs/PERFORMANCE.md` §4): their first frame composes, measures and
 * lays out the tabs that fill the row, not the page; the rest come in the frames after, look the same, and only then
 * are more topics asked for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SavedTabsFirstFrameTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var nearEnds = 0

    /** Whether the conversation is still coming in over the chat list. */
    private var entering by mutableStateOf(false)

    @Test
    fun `the first frame composes a row of tabs, not the page of topics`() {
        setTabs()

        val composed = tabCount()
        assertTrue("Composed $composed tabs in the first frame", composed in VISIBLE_TABS + 1..FIRST_FRAME_TABS)
        assertEquals("Not one label per tab", composed, labelCount())
        assertPastRowEnd(label(composed - 1))
    }

    @Test
    fun `while the conversation comes in, the rest wait, and no more topics are asked for`() {
        entering = true
        setTabs()
        val first = tabCount()

        advanceFrames(PAGE)
        val whileEntering = tabCount()
        composeRule.runOnIdle { entering = false }
        advanceFrames(PAGE)

        assertEquals("Composed more while the conversation came in", first, whileEntering)
        assertEquals("Asked for more topics before every tab was composed", 0, nearEnds)
        assertEquals(PAGE + 1, tabCount())
    }

    @Test
    fun `the rest compose in the frames after, a row at a time`() {
        setTabs()
        val first = tabCount()

        advanceFrames(1)
        val second = tabCount()
        advanceFrames(PAGE)

        assertTrue("Did not grow by at most a row: $first then $second", second in first + 1..first * 2)
        assertEquals(PAGE + 1, tabCount())
        assertEquals(PAGE + 1, labelCount())
    }

    @Test
    fun `what the row shows is the same before and after the rest compose`() {
        setTabs()
        val first = composeRule.onNodeWithTag(ROW).captureToImage()

        advanceFrames(PAGE)
        val all = composeRule.onNodeWithTag(ROW).captureToImage()

        assertEquals(PAGE + 1, tabCount())
        assertSamePixels(first, all)
    }

    @Test
    fun `a tab selected far along is composed in the first frame`() {
        setTabs(selected = FAR)

        assertTrue("The tabs before it were not composed", tabCount() >= FAR + 1)
        composeRule.onNodeWithText(label(FAR)).assertIsOn()
    }

    @Test
    fun `more topics are asked for once every tab is composed and the row nears its end`() {
        setTabs()
        advanceFrames(PAGE)
        val oncePageComposed = nearEnds

        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithTag(ROW).performTouchInput { repeat(SWIPES) { swipeLeft() } }
        composeRule.waitForIdle()

        assertEquals("Asked for more while far from the row's end", 0, oncePageComposed)
        assertEquals(1, nearEnds)
    }

    /** "All" and a page of topics titled by their number, short as tabs get; [selected] is the selected tab's index. */
    private fun setTabs(selected: Int = 0) {
        val tabs =
            listOf(SavedTab(null, UiText.resource(R.string.saved_tab_all))) +
                (1..PAGE).map { SavedTab(it.toLong(), UiText.Plain(label(it))) }
        val state = SavedTabsUiState(tabs.toImmutableList(), selectedTopicId = tabs[selected].topicId)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalCoverEntering provides { entering }) {
                    SavedTabs(state, onSelect = {}, onNearEnd = { nearEnds++ }, modifier = Modifier.testTag(ROW))
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** [count] frames, the main thread running what was posted to it after each, as it does between frames. */
    private fun advanceFrames(count: Int) {
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
    }

    private fun tabCount() =
        composeRule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    private fun labelCount() =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    /** The tab labelled [text] lies past the row's end: the row is full however short the labels. */
    private fun assertPastRowEnd(text: String) {
        val row = composeRule.onNodeWithTag(ROW).fetchSemanticsNode().boundsInRoot
        val tab = composeRule.onNodeWithText(text).fetchSemanticsNode().positionInRoot
        assertTrue("The row's last composed tab starts on screen, at $tab in $row", tab.x >= row.right)
    }

    private fun assertSamePixels(
        expected: ImageBitmap,
        actual: ImageBitmap,
    ) {
        assertEquals(expected.width, actual.width)
        assertEquals(expected.height, actual.height)
        val a = expected.toPixelMap()
        val b = actual.toPixelMap()
        for (x in 0 until a.width) {
            for (y in 0 until a.height) {
                assertEquals("Pixel ($x, $y) differs", a[x, y], b[x, y])
            }
        }
    }

    private fun label(index: Int) = "$index"

    private companion object {
        const val ROW = "tabs"

        /** A page of topics, as `TdlibSavedMessagesTopicRepository` loads them. */
        const val PAGE = 100

        /** At least this many of the narrowest tabs show on a compact phone; the rest of the row is past its end. */
        const val VISIBLE_TABS = 5

        /** A row's worth of tabs at their narrowest on a compact phone, and one past its end: 411 dp over 34 dp, + 2. */
        const val FIRST_FRAME_TABS = 14
        const val FAR = 60

        /** Enough swipes to reach the end of a page of tabs. */
        const val SWIPES = 40
    }
}
