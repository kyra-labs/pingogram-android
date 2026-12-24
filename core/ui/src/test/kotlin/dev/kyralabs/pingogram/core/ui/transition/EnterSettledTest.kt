package dev.kyralabs.pingogram.core.ui.transition

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import dev.kyralabs.pingogram.core.ui.component.CoveringPanes
import dev.kyralabs.pingogram.core.ui.component.CoveringPanesState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [rememberEnterSettled] in a pane over another, as the conversation over the chat list
 * (`docs/adr/0049-chat-list-under-the-conversation.md`): the tab around both came in long ago, so only the pane's own
 * way in counts. Without a pane it is the destination's.
 */
@RunWith(RobolectricTestRunner::class)
class EnterSettledTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val panes = CoveringPanesState()
    private lateinit var scope: CoroutineScope

    /** What the content under test was told last; null until it is composed. */
    private var settled: Boolean? = null

    @Composable
    private fun Content() {
        val now = rememberEnterSettled()
        SideEffect { settled = now }
    }

    /** [Content] over another pane, in a tab that is in ([panes]). */
    private fun setPanes() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            scope = rememberCoroutineScope()
            AnimatedVisibility(visible = true) {
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                    CoveringPanes(state = panes, below = {}, cover = { Content() })
                }
            }
        }
        frames(2)
    }

    private fun start(move: suspend CoveringPanesState.() -> Unit) =
        composeRule.runOnUiThread { scope.launch(start = CoroutineStart.UNDISPATCHED) { panes.move() } }

    private fun frames(count: Int) =
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }

    @Test
    fun `over another pane it settles once the pane is in, not with the tab around it`() {
        setPanes()

        start { cover(tween(SLIDE_MILLIS, easing = LinearEasing)) }
        frames(SLIDE_FRAMES / 2)
        val halfway = settled
        frames(SLIDE_FRAMES / 2 + SPARE_FRAMES)

        assertEquals(false, halfway)
        assertEquals(true, settled)
    }

    @Test
    fun `it stays settled on the pane's way out`() {
        setPanes()
        start { cover(tween(SLIDE_MILLIS)) }
        frames(SLIDE_FRAMES + SPARE_FRAMES)

        start { uncover(tween(SLIDE_MILLIS)) }
        frames(SLIDE_FRAMES / 2)

        assertEquals(true, settled)
    }

    @Test
    fun `a pane that leaves before it is in never settles`() {
        setPanes()
        start { cover(tween(SLIDE_MILLIS)) }
        frames(SLIDE_FRAMES / 2)

        start { uncover(tween(SLIDE_MILLIS)) }
        frames(SLIDE_FRAMES / 2)

        assertEquals(false, settled)
    }

    @Test
    fun `without a pane it settles with its destination`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AnimatedVisibility(
                visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
                enter = fadeIn(tween(SLIDE_MILLIS)),
            ) {
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) { Content() }
            }
        }
        frames(SLIDE_FRAMES / 2)
        val halfway = settled
        frames(SLIDE_FRAMES / 2 + SPARE_FRAMES)

        assertEquals(false, halfway)
        assertEquals(true, settled)
    }

    @Test
    fun `with neither it is settled in the first frame`() {
        var first: Boolean? = null
        composeRule.setContent {
            val now = rememberEnterSettled()
            SideEffect { if (first == null) first = now }
        }
        composeRule.waitForIdle()

        assertEquals(true, first)
    }

    private companion object {
        const val SLIDE_FRAMES = 20
        const val SLIDE_MILLIS = SLIDE_FRAMES * 16

        /** What the effect and the composition after it take. */
        const val SPARE_FRAMES = 4
    }
}
