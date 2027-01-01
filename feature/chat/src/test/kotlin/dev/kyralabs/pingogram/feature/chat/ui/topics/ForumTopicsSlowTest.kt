package dev.kyralabs.pingogram.feature.chat.ui.topics

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.preview.TopicsPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The topic list says after 10 seconds that a page takes long and offers "Try again", as a conversation does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ForumTopicsSlowTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ForumTopicsEvent>()
    private var state by mutableStateOf(TopicsPreviewData.loading)
    private val slow get() = composeRule.onNodeWithText("This is taking longer than usual")

    @Before
    fun setUp() {
        composeRule.mainClock.autoAdvance = false
    }

    private fun show(shown: ForumTopicsUiState) {
        state = shown
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ForumTopicsScreen(state = state, onEvent = { events += it }, onOpenTopic = {}, onBack = {})
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun pass(millis: Long) = composeRule.mainClock.advanceTimeBy(millis)

    /** The words come after 10 seconds, and "Try again" asks for the page and takes them away for 10 more. */
    private fun assertSlowAndTriedAgain() {
        pass(9_000)
        slow.assertDoesNotExist()
        pass(2_000)
        slow.assertIsDisplayed()

        composeRule.onNode(hasText("Try again")).performClick()

        assertEquals(1, events.count { it == ForumTopicsEvent.Retry })
        pass(9_000)
        slow.assertDoesNotExist()
        pass(2_000)
        slow.assertIsDisplayed()
    }

    @Test
    fun `the first page says so in the middle, with Try again`() {
        show(TopicsPreviewData.loading)

        assertSlowAndTriedAgain()
    }

    @Test
    fun `the next page says so below the topics, with Try again`() {
        show(nextPage(topics = 3))

        assertSlowAndTriedAgain()
    }

    @Test
    fun `the page after a slow one has 10 seconds of its own`() {
        show(nextPage(topics = 2))
        pass(11_000)
        slow.assertIsDisplayed()

        state = nextPage(topics = 3)
        pass(9_000)

        slow.assertDoesNotExist()
    }

    /** The first [topics] topics with the next page on its way, all on the screen. */
    private fun nextPage(topics: Int): ForumTopicsUiState {
        val content = TopicsPreviewData.loadingMore.content as TopicsContent.Content
        return TopicsPreviewData.loadingMore.copy(
            content = content.copy(topics = content.topics.take(topics).toImmutableList()),
        )
    }
}
