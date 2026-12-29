package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.feature.chat.ui.TallMessage.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.sign

/**
 * The menu of a message three screens tall (`docs/DESIGN_SYSTEM.md` §6 "Message actions"), held near its start, its
 * middle and its end, in every frame from the press until it is gone: the copy starts and ends exactly over the
 * original, its text stays where it is but for the pressed line's way out from under the menu, and only its edges move.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class TallMessageMenuTest(
    private val held: Held,
    private val direction: LayoutDirection,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }

    @Test
    fun `only the copy's edges move, from the original to its room and back`() {
        robot.setScreen { screen ->
            // As in the app, whose SharedTransitionLayout is around every screen.
            LookaheadScope { CompositionLocalProvider(LocalLayoutDirection provides direction, content = screen) }
        }
        val list = Span(bounds(MESSAGE_LIST_TEST_TAG).top.toInt(), composeRule.activity.window.decorView.height)
        val at = held.scroll(robot, list)
        val shown = Span(maxOf(list.top, robot.rowTop().toInt()), minOf(list.bottom, robot.rowBottom().toInt()))
        val before = robot.image()

        val pressed = robot.hold(at)
        val opening = robot.frames()
        val moved = opening.last().text!! - opening.first().text!!
        val line = robot.lineAt(at + moved)
        val room = Span(MARGIN, bounds(MESSAGE_ACTIONS_TAG).top.toInt() - MARGIN)
        val message = Span((robot.rowTop() + moved).toInt(), (robot.rowBottom() + moved).toInt())
        val inRoom = Span(maxOf(message.top, room.top), minOf(message.bottom, room.bottom))
        val beside = robot.besideText()
        robot.tapBeside()
        val closing = robot.frames()

        assertTrue("The first frame is the pressed original", opening.first().image.sameAs(pressed))
        val copies = closing.filter { it.text != null }
        assertTrue("The last frame is the original", copies.last().image.sameAs(before))
        assertTrue("And so it is without the copy", closing.last().run { text == null && image.sameAs(before) })

        // The pressed line stays, or goes just as far as it takes to show all of it.
        assertTrue("$line in $room", line.top >= room.top && line.bottom <= room.bottom)
        if (at.toInt() in room.top + LINE..room.bottom - LINE) {
            val places = (opening + copies).map { it.text }.toSet()
            assertEquals("The text stays", setOf(opening.first().text), places)
        } else {
            assertTrue("$moved, up to ${room.bottom}", moved < 0 && room.bottom - line.bottom <= LINE)
        }

        // What shows of the copy, by the color of its bubble in a column beside its text: in its room, all of the color
        // but where the copy goes on, over a soft edge.
        val solid =
            Span(
                inRoom.top + if (message.top < room.top) SOFT_EDGE else 0,
                inRoom.bottom - if (message.bottom > room.bottom) SOFT_EDGE else 0,
            )
        val middle = (inRoom.top + inRoom.bottom) / 2
        // Meanwhile the press fades, which can move the place an edge is read at by a pixel.
        assertEdges("Opening", opening.map { it.run(beside, middle) }, from = shown, to = solid, wobble = 1)
        assertEdges("Closing", copies.map { it.run(beside, middle) }, from = solid, to = shown)
    }

    /**
     * That [edges] go [from] one place [to] the other without turning back, by more than [wobble], but for a spring's
     * small overshoot.
     */
    private fun assertEdges(
        name: String,
        edges: List<Span>,
        from: Span,
        to: Span,
        wobble: Int = 0,
    ) {
        assertEnds("$name from", from, edges.first())
        assertEnds("$name to", to, edges.last())
        listOf(Span::top, Span::bottom).forEach { side ->
            val way = edges.map(side)
            val least = minOf(side(from), side(to)) - CORNER
            val most = maxOf(side(from), side(to)) + CORNER
            assertTrue("$name, $least to $most: $way", way.all { it in least..most })
            val there = way.takeWhile { abs(it - side(to)) > CORNER }
            val toward = (side(to) - side(from)).sign
            val turnsBack = there.zipWithNext().any { (one, next) -> (next - one) * toward < -wobble }
            assertFalse("$name, back: $way", turnsBack)
        }
    }

    private fun assertEnds(
        name: String,
        expected: Span,
        actual: Span,
    ) = assertTrue(
        "$name $expected: $actual",
        abs(expected.top - actual.top) <= CORNER && abs(expected.bottom - actual.bottom) <= CORNER,
    )

    private fun bounds(tag: String) =
        composeRule.onNode(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

    /** Where the message is held: scrolls there, and says at which height of the window. */
    enum class Held(
        internal val scroll: (TallMessageRobot, list: Span) -> Float,
    ) {
        NearItsStart({ robot, list ->
            robot.scrollTopTo(list.top + 200f)
            robot.rowTop() + 60f
        }),
        InItsMiddle({ robot, list ->
            robot.scrollTopTo(list.top - 900f)
            list.top + 250f
        }),
        LowInItsMiddle({ robot, list ->
            robot.scrollTopTo(list.top - 900f)
            list.bottom - 100f
        }),
        NearItsEnd({ robot, _ ->
            robot.rowBottom() - 60f
        }),
    }

    companion object {
        /** The room around the menu, `spacing.small` at this density, and no less than a line of the message's text. */
        private const val MARGIN = 8
        private const val LINE = 24

        /** `spacing.extraLarge`. */
        private const val SOFT_EDGE = 24

        /** How far into the bubble its round corners reach beside the text; more than the springs overshoot. */
        private const val CORNER = 16

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, {1}")
        fun parameters() = Held.entries.flatMap { held -> LayoutDirection.entries.map { arrayOf(held, it) } }
    }
}
