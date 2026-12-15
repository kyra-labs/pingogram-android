package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.composer.COMPOSER_FIELD_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The conversation's first frames before its first state, frame by frame on the test clock: the top bar of the chat
 * as memory knows it ([KnownConversation]) in the first, the composer in the second, on its own; and the first state,
 * when it shows what was known, composes neither again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatOpenFramesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val counter = RecompositionCounter()
    private val chat = ChatPreviewData.privateChat
    private val known = KnownConversation(checkNotNull(chat.header), chat.composer)

    /** Before its first value, as the view model's state starts. */
    private var state by mutableStateOf(ChatUiState())

    /** False until the clock is held, so the screen's first frame is one the test advances. */
    private var shown by mutableStateOf(false)

    @Test
    fun `the top bar shows the chat in the first frame, and the composer comes in the next one`() {
        setScreen()

        frame()
        val titleInFirst = count(hasText(TITLE))
        val composerInFirst = count(hasTestTag(COMPOSER_FIELD_TEST_TAG))
        frame()

        assertEquals("No title in the first frame", 1, titleInFirst)
        assertEquals("The composer composed in the first frame", 0, composerInFirst)
        assertEquals("No composer in the second frame", 1, count(hasTestTag(COMPOSER_FIELD_TEST_TAG)))
    }

    @Test
    fun `the first state, as it was known, composes neither the top bar nor the composer again`() {
        setScreen()
        repeat(SETTLE_FRAMES) { frame() }
        counter.reset()

        state = chat
        repeat(SETTLE_FRAMES) { frame() }

        val again = counter.recomposedOwnFunctions.filter { name -> BARS.any { it in name } }
        assertEquals(emptyList<String>(), again)
        composeRule.onNodeWithText(TITLE).assertExists()
        composeRule.onNodeWithTag(COMPOSER_FIELD_TEST_TAG).assertExists()
    }

    private fun setScreen() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                if (shown) ChatScreen(state = state, known = known, onEvent = {}, onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        counter.start()
        shown = true
        // Applied now, so the next frame the test advances is the screen's first.
        Snapshot.sendApplyNotifications()
    }

    private fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun count(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    private companion object {
        const val TITLE = "Ada Lovelace"
        const val SETTLE_FRAMES = 4

        /** The files of the top bar's and the composer's composables. */
        val BARS = listOf("ChatTitleKt", "ChatTopBarKt", "ComposerKt", "ComposerFieldKt", "ComposerButtonsKt")
    }
}
