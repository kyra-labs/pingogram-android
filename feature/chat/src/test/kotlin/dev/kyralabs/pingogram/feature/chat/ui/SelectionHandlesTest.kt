package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.selection.LocalTextClassifierCoroutineContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.component.scrollingListState
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.composer.COMPOSER_BAR_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.preview.PinnedPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ScheduledPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledContent
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ScheduledMessagesScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The handles of a text selected in the list ([SelectedMessageText]) show only between the bars that float over it,
 * where the text itself runs on under them.
 */
@RunWith(RobolectricTestRunner::class)
// Selecting shows the platform magnifier, whose window Robolectric cannot draw.
@Config(qualifiers = COMPACT, shadows = [NoMagnifier::class])
class SelectionHandlesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val listState: LazyListState = scrollingListState()
    private val lift = MessageLiftState(showsPartMenus = true)

    @Test
    fun `behind the bars over the top of the list no handle shows, and both do again as the word comes back`() {
        setConversation(SHORT)
        hidesBehind(TOP_BARS_TEST_TAG)
    }

    @Test
    fun `behind the message field no handle shows, and both do again as the word comes back`() {
        setConversation(SHORT)
        hidesBehind(COMPOSER_BAR_TEST_TAG)
    }

    @Test
    fun `behind the message field that edits a scheduled message no handle shows either`() {
        val messages = (conversation(SHORT).content as ChatContent.Content).items
        val editing = ScheduledPreviewData.editing.copy(content = ScheduledContent.Content(messages))
        setScreen { ScheduledMessagesScreen(editing, onEvent = {}, onBack = {}, listState = listState, lift = lift) }
        hidesBehind(COMPOSER_BAR_TEST_TAG)
    }

    @Test
    fun `of a selection that starts behind the bars only the handle at its end shows`() {
        val text = (1..WORDS).joinToString(" ") { "word$it" }
        setConversation(text)
        holdWord(text)
        composeRule.runOnIdle { lift.textSelection.state.select(TextRange(0, text.length)) }
        composeRule.waitForIdle()
        assertEquals("In the open", 2, handles())

        moveText(text, by = bounds(TOP_BARS_TEST_TAG).top - bounds(text).top)

        assertTrue("It goes on below them", bounds(text).bottom > bounds(TOP_BARS_TEST_TAG).bottom)
        assertEquals("Its start behind them", 1, handles())
    }

    @Test
    fun `an area that ends at the bars keeps its size and is still drawn under them`() {
        var ends by mutableStateOf(false)
        val topBars = mutableIntStateOf(30)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Box(Modifier.size(100.dp).liftViewport(lift, listState, PaddingValues(bottom = 20.dp), topBars)) {
                    val area = if (ends) Modifier.endsAtBars() else Modifier
                    Box(area.size(100.dp).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        val whole = composeRule.onNode(isRoot()).captureToImage().asAndroidBitmap()

        composeRule.runOnIdle { ends = true }
        val cut = composeRule.onNode(isRoot()).captureToImage().asAndroidBitmap()

        assertTrue(cut.sameAs(whole))
    }

    /** Selects a word of the short message, scrolls it behind [bar] and back. */
    private fun hidesBehind(bar: String) {
        holdWord(SHORT)
        assertEquals("In the open", 2, handles())
        val way = bounds(bar).center.y - bounds(SHORT).bottom

        moveText(SHORT, by = way)
        assertTrue("In the list", bounds(SHORT).bottom in list().top..list().bottom)
        assertEquals("Behind it", 0, handles())
        assertTrue(lift.textSelection.isActive)

        moveText(SHORT, by = -way)
        assertEquals("Back in the open", 2, handles())
    }

    private fun conversation(heldText: String): ChatUiState =
        plainConversation(MESSAGES) { if (it == HELD) heldText else "Message $it" }
            .copy(pinnedBar = PinnedPreviewData.one)

    private fun setConversation(heldText: String) =
        setScreen { ChatScreen(conversation(heldText), {}, onBack = {}, listState = listState, lift = lift) }

    private fun setScreen(screen: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalTextContextMenuToolbarProvider provides RecordingMenuProvider(),
                LocalTextClassifierCoroutineContext provides EmptyCoroutineContext,
            ) {
                PingogramTheme(dynamicColor = false, content = screen)
            }
        }
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(MESSAGES - LOWEST) } }
        composeRule.waitForIdle()
    }

    /** Holds the first word of [text]. */
    private fun holdWord(text: String) {
        val at = bounds(text).topLeft + Offset(INSET, 2 * INSET)
        composeRule.onAllNodes(isRoot()).onFirst().performTouchInput { longClick(at) }
        composeRule.waitForIdle()
    }

    /** Scrolls the list until [text] is [by] pixels further down. */
    private fun moveText(
        text: String,
        by: Float,
    ) {
        val before = bounds(text).top
        composeRule.onNode(isList).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
        composeRule.waitForIdle()
        assertEquals(before + by, bounds(text).top, 1f)
    }

    private fun handles(): Int = composeRule.onAllNodes(isShownHandle).fetchSemanticsNodes().size

    private fun list(): Rect = composeRule.onNode(isList).fetchSemanticsNode().boundsInWindow

    /** Where the bar tagged [text], or the message that says it, is in the window, whatever covers it. */
    private fun bounds(text: String): Rect {
        val node =
            if (text == TOP_BARS_TEST_TAG || text == COMPOSER_BAR_TEST_TAG) {
                composeRule.onNodeWithTag(text)
            } else {
                composeRule.onNode(hasText(text), useUnmergedTree = true)
            }
        return node
            .fetchSemanticsNode()
            .layoutInfo.coordinates
            .run { Rect(positionInWindow(), size.toSize()) }
    }

    private companion object {
        const val MESSAGES = 60

        /** The message whose text is selected, and the one that starts out right above the message field. */
        const val HELD = 40
        const val LOWEST = 44
        const val SHORT = "Message 40, short"
        const val WORDS = 40
        const val INSET = 4f

        val isList =
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

        /** The platform's selection handles that are drawn, as foundation marks them for its own tests. */
        val isShownHandle =
            SemanticsMatcher("is a handle that shows") { node ->
                node.config.any { it.key.name == "SelectionHandleInfo" && "visible=true" in it.value.toString() }
            }
    }
}
