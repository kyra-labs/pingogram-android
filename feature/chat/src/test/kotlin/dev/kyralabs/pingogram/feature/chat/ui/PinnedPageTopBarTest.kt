package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageEvent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPagePreviewData
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The pinned messages page's top bar is the conversation's compact one (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages
 * page"): "Pinned messages" over the count, one heading, and "More options" with the search and, where the user may
 * unpin, "Unpin all".
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedPageTopBarTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<PinnedPageEvent>()

    private fun show(state: PinnedPageUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedMessagesScreen(state = state, onEvent = events::add, onBack = {})
            }
        }
    }

    @Test
    fun `the title and the count read as one heading`() {
        show(PinnedPagePreviewData.content)

        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        composeRule.onNode(heading and hasText("23 messages", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pinned_page_title), useUnmergedTree = true).assertIsDisplayed()
        composeRule.assertAccessible()
    }

    @Test
    fun `more options opens the search, and unpins them all where the user may`() {
        show(PinnedPagePreviewData.content)

        composeRule.onNodeWithContentDescription(string(R.string.chat_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.pinned_unpin_all)).assertIsDisplayed()
        composeRule.assertAccessible()
        composeRule.onNodeWithText(string(R.string.pinned_search)).performClick()

        assertEquals(PinnedPageEvent.OpenSearch, events.last())
    }

    @Test
    fun `without the right to unpin, more options only searches`() {
        show(PinnedPagePreviewData.content.copy(canUnpin = false))

        composeRule.onNodeWithContentDescription(string(R.string.chat_more_options)).performClick()

        composeRule.onNodeWithText(string(R.string.pinned_search)).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasText(string(R.string.pinned_unpin_all))).fetchSemanticsNodes().size)
    }

    private fun string(id: Int): String = composeRule.activity.getString(id)
}
