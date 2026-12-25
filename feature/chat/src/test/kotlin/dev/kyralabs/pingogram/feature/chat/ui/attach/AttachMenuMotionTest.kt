package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.RecompositionCounter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * How the attach menu moves (`docs/DESIGN_SYSTEM.md` §6 "Attach menu"): the bar grows and shrinks with it as one piece
 * on a spring, the messages following its top in the same frame, and no frame of it recomposes the menu or the
 * composer; with animations off it is there in the next frame.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AttachMenuMotionTest {
    /** The system's animator duration scale, as Compose applies it to every animation; 0 turns them off. */
    private val durationScale =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = durationScale)

    private val menu by lazy { AttachMenuRobot(composeRule) }

    @Test
    fun `the bar grows and shrinks with the menu, and the newest message stays as far from it in every frame`() {
        menu.setScreen()
        composeRule.mainClock.autoAdvance = false
        val rest = frame()

        menu.attach.performClick()
        val opening = frames()
        menu.attach.performClick()
        val closing = frames()

        val gap = rest.bar - rest.message
        (opening + closing).forEach { assertEquals("$it", gap, it.bar - it.message, 0f) }
        val way = rest.bar - opening.last().bar
        assertTrue("the bar grows by $way", way > 0)
        val steps = (listOf(rest) + opening + closing).zipWithNext { from, to -> abs(to.bar - from.bar) }
        assertTrue("no frame moves far: $steps", steps.max() < way / MIN_FRAMES)
        assertEquals(rest, closing.last())
        assertFalse(menu.hasOptions)
    }

    @Test
    fun `the menu growing recomposes neither the composer nor its options`() {
        val counter = RecompositionCounter()
        counter.start()
        menu.setScreen()
        composeRule.mainClock.autoAdvance = false
        counter.reset()

        menu.attach.performClick()
        repeat(STARTING_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.waitForIdle()
        assertTrue("the button turns: ${counter.names()}", "AttachButton" in counter.names())
        counter.reset()
        frames()

        assertEquals(emptyList<String>(), counter.names().filter { it in STILL })
    }

    @Test
    fun `with animations off the menu is there in the next frame`() {
        durationScale.scaleFactor = 0f
        menu.setScreen()
        composeRule.mainClock.autoAdvance = false

        menu.attach.performClick()
        val bars = frames().map { it.bar }

        assertEquals("$bars", 1, bars.drop(2).distinct().size)
        assertTrue(menu.hasOptions)
    }

    /** The composables of the app that recomposed, by their own names. */
    private fun RecompositionCounter.names(): List<String> =
        recomposedOwnFunctions.map { it.substringAfterLast('.').substringBefore('-') }

    /** Where the bar's top and the newest message's bottom are in a frame, in pixels. */
    private data class Frame(
        val bar: Float,
        val message: Float,
    )

    private fun frames(): List<Frame> =
        List(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            frame()
        }

    private fun frame() =
        Frame(
            bar = menu.bar.positionInRoot.y,
            message =
                composeRule
                    .onNodeWithText(NEWEST, useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .run { positionInRoot.y + size.height },
        )

    private companion object {
        const val NEWEST = "See you there!"
        const val FRAMES = 60

        /** What must not recompose as the menu grows: the composer, its field, the button and the menu. */
        val STILL =
            setOf(
                "Composer",
                "ComposerPill",
                "ComposerField",
                "AttachButton",
                "AttachMenuArea",
                "AttachOptions",
                "AttachTile",
            )

        /** The menu's first composition, and the button's in its checked colors. */
        const val STARTING_FRAMES = 3

        /** The bar's way up or down takes more frames than this. */
        const val MIN_FRAMES = 5
    }
}
