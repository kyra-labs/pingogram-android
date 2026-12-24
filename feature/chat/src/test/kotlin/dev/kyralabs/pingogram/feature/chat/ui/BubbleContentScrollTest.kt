package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A bare message's content changes by itself twice in one frame, with a scroll in between: a label joins it, the list
 * measures it as it scrolls, then its stand-in leaves while the row follows a swipe. The row must not make Compose
 * place the content before it is measured again: placing what left crashes the app. It takes a shared transition
 * layout, which the whole app is in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubbleContentScrollTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val listState = LazyListState(firstVisibleItemIndex = MESSAGES / 2)
    private lateinit var swipe: SwipeToReplyState
    private var hasLabel by mutableStateOf(false)
    private var hasStandIn by mutableStateOf(true)

    @Test
    fun `content can change as the list scrolls`() = changesInAScroll { content -> content() }

    @Test
    fun `content with reactions can change as the list scrolls`() =
        changesInAScroll { content ->
            WithReactionBadges(isOutgoing = false, overlap = 0.dp, Modifier, bubble = content) { Text("👍 2") }
        }

    @Test
    fun `content with a label below can change as the list scrolls`() =
        changesInAScroll { content ->
            WithFooter(isOutgoing = false, Modifier, bubble = content) { Text("2 comments") }
        }

    @Test
    fun `content with its sender's name above can change as the list scrolls`() =
        changesInAScroll { content -> WithNameAbove(Modifier, name = { Text("Ada") }, bubble = content) }

    @Test
    fun `content with the share button beside it can change as the list scrolls`() =
        changesInAScroll { content ->
            WithShareButton(isOutgoing = false, rememberShareButtonStyle(), onShare = {}, Modifier, bubble = content)
        }

    private fun changesInAScroll(frame: @Composable (content: @Composable () -> Unit) -> Unit) {
        show(frame)

        change { hasLabel = true }
        composeRule.runOnUiThread { listState.dispatchRawDelta(SCROLL) }
        change {
            hasStandIn = false
            swipe.draggable.dispatchRawDelta(SWIPE)
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        assertTrue("${swipe.offset}", swipe.offset > 0f)
        composeRule.onAllNodesWithText(STAND_IN).assertCountEquals(0)
    }

    private fun show(frame: @Composable (content: @Composable () -> Unit) -> Unit) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                swipe = rememberSwipeToReply(messageId = 1, onEvent = {}, rememberSwipeReplyStyle())
                SharedTransitionLayout {
                    LazyColumn(Modifier.fillMaxSize(), listState) {
                        items(MESSAGES, key = { it }) { Box { MessageRow(frame) } }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    @Composable
    private fun MessageRow(frame: @Composable (content: @Composable () -> Unit) -> Unit) {
        WithAvatarColumn(
            isOutgoing = false,
            modifier = remember { Modifier.fillMaxWidth().swipeOffset(swipe) },
            avatarColumn = { SenderAvatarColumn(SenderAvatar(2, UiText.Plain("Ada"), null, null)) },
        ) {
            frame { Column { Box { Box { Content() } } } }
        }
    }

    /** Content of one size that recomposes alone, as a sticker or a round video message does. */
    @Composable
    private fun Content() {
        Box(Modifier.size(CONTENT_SIDE.dp)) {
            if (hasStandIn) Text(STAND_IN)
            if (hasLabel) Text("0:12")
        }
    }

    /** [block]'s change, taken by the recomposer, which then waits for the next frame. */
    private fun change(block: () -> Unit) =
        composeRule.runOnUiThread {
            block()
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.scheduler.runCurrent()
        }

    private companion object {
        const val MESSAGES = 60
        const val CONTENT_SIDE = 100
        const val STAND_IN = "🐱"

        /** Far enough for the list to measure its rows again. */
        const val SCROLL = 400f
        const val SWIPE = 20f
    }
}
