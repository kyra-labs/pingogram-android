package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A conversation that loads says after 10 seconds that this takes long and offers "Try again" ([ChatLoading]), once
 * and politely for screen readers, and starts a new wait after a tap on it and once its chat is found.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatLoadingTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatEvent>()
    private var state by mutableStateOf(ChatPreviewData.loading)
    private val slow get() = composeRule.onNodeWithText("This is taking longer than usual")
    private val retry get() = composeRule.onNodeWithText("Try again")

    @Before
    fun setUp() {
        composeRule.mainClock.autoAdvance = false
    }

    private fun show() {
        composeRule.setContent { Conversation() }
        composeRule.mainClock.advanceTimeByFrame()
    }

    @Composable
    private fun Conversation() {
        PingogramTheme(dynamicColor = false) {
            ChatScreen(state = state, onEvent = { events += it }, onBack = {})
        }
    }

    private fun pass(millis: Long) = composeRule.mainClock.advanceTimeBy(millis)

    @Test
    fun `nothing is said for 10 seconds, then that it takes long, with Try again`() {
        show()

        pass(9_900)
        slow.assertDoesNotExist()
        retry.assertDoesNotExist()

        pass(1_000)
        slow.assertIsDisplayed()
        retry.assertIsDisplayed()
    }

    @Test
    fun `the words are the one polite live region`() {
        show()
        pass(11_000)

        slow.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertCountEquals(1)
    }

    @Test
    fun `Try again loads again and takes the words away, for 10 seconds more`() {
        show()
        pass(11_000)

        retry.performClick()
        assertEquals(listOf(ChatEvent.Retry), events.filterIsInstance<ChatEvent.Retry>())

        pass(9_000)
        slow.assertDoesNotExist()
        pass(2_000)
        slow.assertIsDisplayed()
    }

    @Test
    fun `a chat found meanwhile has 10 seconds of its own for its messages`() {
        state = ChatPreviewData.loading.copy(header = null)
        show()
        pass(6_000)

        state = ChatPreviewData.loading
        pass(9_000)
        slow.assertDoesNotExist()

        pass(2_000)
        slow.assertIsDisplayed()
    }

    @Test
    fun `the messages take the words' place`() {
        show()
        pass(11_000)

        state = ChatPreviewData.privateChat
        pass(1_000)

        slow.assertDoesNotExist()
        retry.assertDoesNotExist()
    }

    @Test
    fun `a rotation keeps the words`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Conversation() }
        pass(11_000)

        restoration.emulateSavedInstanceStateRestore()
        pass(100)

        slow.assertIsDisplayed()
    }
}
