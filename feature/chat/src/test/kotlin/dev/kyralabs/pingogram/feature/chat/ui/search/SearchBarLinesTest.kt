package dev.kyralabs.pingogram.feature.chat.ui.search

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatSearchEvent
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.composer.COMPOSER_BAR_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatSearchPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The lines of the search's bar (`docs/DESIGN_SYSTEM.md` §6, "In-chat search") on a 360 dp wide phone: one while the
 * picked sender's chip and the counter fit beside the buttons, else a second one above them, on which all of the
 * counter can be read.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h400dp-xhdpi")
class SearchBarLinesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(ChatSearchPreviewData.found)
    private val events = mutableListOf<ChatEvent>()

    @Test
    fun `at normal text everything is on one line`() {
        setBar()

        STATES.forEach { assertEquals(it.results.toString(), ONE_LINE, heightOf(it)) }
        SENDER_STATES.forEach { assertEquals("with a sender, ${it.results}", ONE_LINE, heightOf(it)) }
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent the counter has a line above the buttons, which stay where they are`() {
        setBar()

        STATES.forEach {
            assertEquals(it.results.toString(), TWO_LINES, heightOf(it))
            assertTrue(older().top >= text(it.results).boundsInRoot().bottom)
            assertEquals("the buttons' distance to the bar's end", BELOW_BUTTONS, bar().bottom.dp - older().bottom.dp)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent all of the counter can be read`() {
        setBar()

        (STATES + FAILED + SENDER_STATES + SENDER_FAILED).forEach {
            show(it)
            assertTrue(it.results.toString(), text(it.results).layout().isWhole)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent the sender's name shows, and all of the chip removes them`() {
        setBar()

        (SENDER_STATES + SENDER_FAILED).forEach {
            show(it)
            val shown = text(NAME).layout().run { getLineEnd(0, visibleEnd = true) }
            assertTrue("$shown letters of the name with ${it.results}", shown >= "Grace".length)
            assertTrue(chip().height.dp >= 48.dp)
        }
        composeRule.assertAccessible()
        composeRule.onNodeWithContentDescription(CHIP).performClick()

        assertEquals(listOf<ChatEvent>(ChatSearchEvent.ClearSender), events)
    }

    @Test
    @Config(fontScale = 1.15f)
    fun `at a text size where the name would be gone, the chip has the line above`() {
        setBar()

        STATES.forEach { assertEquals(it.results.toString(), ONE_LINE, heightOf(it)) }
        SENDER_STATES.forEach { assertEquals(it.results.toString(), TWO_LINES, heightOf(it)) }
    }

    @Test
    @Config(fontScale = 1.15f)
    fun `the bar grows upwards in motion as the chip comes, the buttons staying where they are`() {
        setBar()
        val buttons = older()
        composeRule.mainClock.autoAdvance = false
        state = ChatSearchPreviewData.withSender

        val heights =
            List(FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                assertEquals("the older results' button in frame $it", buttons, older())
                bar().height.dp
            }

        assertTrue("$heights", heights.any { it > ONE_LINE && it < TWO_LINES })
        assertEquals(TWO_LINES, heights.last())
    }

    @Test
    @Config(qualifiers = "w600dp-h400dp-xhdpi", fontScale = 2f)
    fun `at 200 percent everything is on one line where it fits`() {
        setBar()

        (STATES + SENDER_STATES).forEach { assertEquals(it.results.toString(), ONE_LINE, heightOf(it)) }
    }

    @Test
    @Config(qualifiers = "pt-rBR-w360dp-h400dp-xhdpi")
    fun `at normal text a language with longer words has the line above`() {
        setBar()

        STATES.forEach { assertEquals(it.results.toString(), TWO_LINES, heightOf(it)) }
        show(ChatSearchPreviewData.noResults)
        assertTrue(text(SearchResults.NoResults).layout().isWhole)
    }

    private fun setBar() =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    ChatSearchBottomBar(state, onEvent = { events += it })
                }
            }
        }

    private fun show(search: ChatSearchUiState) {
        state = search
        composeRule.waitForIdle()
    }

    private fun heightOf(search: ChatSearchUiState): Dp {
        show(search)
        return bar().height.dp
    }

    private fun bar(): Rect = composeRule.onNodeWithTag(COMPOSER_BAR_TEST_TAG).boundsInRoot()

    private fun older(): Rect =
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.search_older)).boundsInRoot()

    private fun chip(): Rect = composeRule.onNodeWithContentDescription(CHIP).fetchSemanticsNode().touchBoundsInRoot

    private fun text(results: SearchResults): SemanticsNodeInteraction =
        with(composeRule.activity) {
            when (results) {
                is SearchResults.Found -> {
                    val more = results.isTotalApproximate
                    val position = if (more) R.string.search_position_more else R.string.search_position
                    text(getString(position, results.position, results.total))
                }

                SearchResults.Searching -> {
                    text(getString(R.string.search_searching))
                }

                SearchResults.NoResults -> {
                    text(getString(R.string.search_no_results))
                }

                else -> {
                    text(getString(R.string.search_retry))
                }
            }
        }

    private fun text(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)

    private fun SemanticsNodeInteraction.boundsInRoot(): Rect = fetchSemanticsNode().boundsInRoot

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult =
        buildList {
            checkNotNull(fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action)(this)
        }.single()

    /** Whether all of the text shows, on one line. */
    private val TextLayoutResult.isWhole: Boolean
        get() = lineCount == 1 && !isLineEllipsized(0) && size.width >= multiParagraph.maxIntrinsicWidth

    private val Float.dp: Dp get() = with(composeRule.density) { toDp() }

    private companion object {
        const val NAME = "Grace Hopper"
        const val CHIP = "Messages from $NAME"
        const val FRAMES = 60
        val ONE_LINE = 64.dp
        val TWO_LINES = 112.dp

        /** The bar's padding, and what a button leaves of its touch target. */
        val BELOW_BUTTONS = 12.dp

        /** What every search shows, in a group. */
        val STATES = with(ChatSearchPreviewData) { listOf(searching, found, noResults) }
        val FAILED = ChatSearchPreviewData.failed
        val SENDER_STATES =
            with(ChatSearchPreviewData) {
                listOf(withSender) + STATES.map { withSender.copy(results = it.results) }
            }
        val SENDER_FAILED = ChatSearchPreviewData.withSender.copy(results = FAILED.results)
    }
}
