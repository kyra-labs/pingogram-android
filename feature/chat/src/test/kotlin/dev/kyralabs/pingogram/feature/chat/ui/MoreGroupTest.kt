package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** How the menu next to a message and the message make room for what unfolds under "More" ([MoreGroup]). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class MoreGroupTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }

    private fun openMenu(chat: ChatUiState) {
        robot.sheet = robot.sheet.copy(actions = ACTIONS)
        robot.setScreen(chat) { screen -> CompositionLocalProvider(LocalSwitchedOffActions provides ALL) { screen() } }
        composeRule.holdBubble(TallMessages.START)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun toggleMore() {
        val more = composeRule.activity.getString(R.string.message_actions_more)
        composeRule
            .onNode(hasText(more) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    /** What [place] says in each frame from now on, until it rests. */
    private fun <T> frames(place: () -> T): List<T> {
        val frames = mutableListOf(place())
        while (frames.size < AT_REST || frames.takeLast(AT_REST).distinct().size > 1) {
            check(frames.size < MOST_FRAMES) { "Still moving" }
            composeRule.mainClock.advanceTimeByFrame()
            frames += place()
        }
        return frames
    }

    private fun menu(): Rect = composeRule.onNodeWithTag(MESSAGE_ACTIONS_TAG).fetchSemanticsNode().boundsInRoot

    private fun List<Float>.largestStep() = zipWithNext { before, after -> abs(after - before) }.max()

    @Test
    fun `the menu gets wider with the actions that unfold, and narrower as they fold`() {
        openMenu(TallMessages.shortPost)
        val closed = menu().width

        toggleMore()
        val opening = frames { menu().width }
        val wider = opening.last() - closed
        assertTrue("Wider by $wider", wider > SOME)
        assertTrue("Widened ${opening.largestStep()} of $wider in a frame", opening.largestStep() < wider / 3)

        toggleMore()
        val closing = frames { menu().width }
        assertEquals(closed, closing.last(), 0f)
        assertTrue("Narrowed ${closing.largestStep()} of $wider in a frame", closing.largestStep() < wider / 3)
    }

    @Test
    fun `a message that fits above the closed menu makes room for the open one without a jump`() {
        openMenu(TallMessages.middlePost)
        val closed = textTop()
        val height = menu().height

        toggleMore()
        val opening = frames { textTop() to menu().height }
        assertTrue("The menu grew by ${menu().height - height}", menu().height > height + SOME)
        assertTrue("The message moved up", textTop() < closed)
        opening.assertNoJump()

        toggleMore()
        val closing = frames { textTop() to menu().height }
        assertEquals(closed, textTop(), 1f)
        closing.assertNoJump()
    }

    /** In no frame the message moves by more than the menu grew or shrank, give or take what is rounded. */
    private fun List<Pair<Float, Float>>.assertNoJump() =
        zipWithNext { (top, height), (nextTop, nextHeight) ->
            val moved = abs(nextTop - top)
            val grown = abs(nextHeight - height)
            assertTrue("Moved $moved as the menu grew by $grown", moved <= grown + 1f)
        }

    private fun textTop(): Float = with(TallMessageRobot) { checkNotNull(robot.copy()).top() }

    private companion object {
        val ALL = MessageMenuItem.entries.toImmutableSet()
        val ACTIONS =
            persistentListOf(
                MessageAction.Reply,
                MessageAction.ReplyElsewhere,
                MessageAction.RemindMe,
                MessageAction.Copy,
                MessageAction.Translate,
                MessageAction.Listen,
                MessageAction.CopyLink,
                MessageAction.Forward,
                MessageAction.Edit,
                MessageAction.Pin,
                MessageAction.Bookmark,
                MessageAction.Select,
                MessageAction.Report,
                MessageAction.Delete,
            )

        /** At one pixel per dp: less than the menu's width or height changes by in all. */
        const val SOME = 20f
        const val AT_REST = 10
        const val MOST_FRAMES = 200
    }
}
