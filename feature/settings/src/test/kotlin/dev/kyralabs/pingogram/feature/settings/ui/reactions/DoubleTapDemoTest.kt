package dev.kyralabs.pingogram.feature.settings.ui.reactions

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.testing.windowFrames
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.RecompositionCounter
import dev.kyralabs.pingogram.feature.settings.ui.demo.PlayOnPick
import dev.kyralabs.pingogram.feature.settings.ui.setAnimatorDurationScale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The drawn bubble above each side's choices ([DoubleTapDemo]): still as the page opens, a pick taps it twice and shows
 * what follows, once, and rests on it; with reduced motion it shows that at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class DoubleTapDemoTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var action by mutableStateOf(DoubleTapAction.Reply)
    private var opening by mutableIntStateOf(0)
    private lateinit var demo: DoubleTapMotion

    @After
    fun turnAnimationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `picking any action ends as the page opens with it, and each looks different`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                key(opening) { DoubleTapDemo(outgoing = false, action = action, reaction = "🔥") }
            }
        }

        val pictures = DoubleTapAction.entries.associateWith { opened(it) }
        for (picked in DoubleTapAction.entries) {
            for (before in DoubleTapAction.entries - picked) {
                opened(before)
                action = picked
                assertTrue("$before to $picked", picture().sameAs(pictures.getValue(picked)))
            }
        }
        val kinds = pictures.values.toList()
        for (index in kinds.indices) {
            assertFalse("action $index", kinds.drop(index + 1).any { it.sameAs(kinds[index]) })
        }
    }

    @Test
    fun `a pick is two taps, and only then the badge or the reply strip`() {
        showDemo()

        val react = pick(DoubleTapAction.React)
        assertTwoTaps(react)
        assertTrue("the badge came with the taps", react.takeWhile { it.reacted == 0f }.lastTap() == react.lastTap())
        assertRests(Frame(tap = 0f, reacted = 1f, replying = 0f))

        val reply = pick(DoubleTapAction.Reply)
        assertTwoTaps(reply)
        assertTrue("the strip came with the taps", reply.takeWhile { it.replying == 0f }.lastTap() == reply.lastTap())
        assertRests(Frame(tap = 0f, reacted = 0f, replying = 1f))
    }

    @Test
    fun `for nothing there are only the taps`() {
        showDemo()

        val frames = pick(DoubleTapAction.Nothing)

        assertTwoTaps(frames)
        assertTrue("a badge showed", frames.all { it.reacted == 0f })
        assertTrue("the strip came back", frames.drop(frames.lastTap()).all { it.replying < SETTLING })
        assertRests(Frame(tap = 0f, reacted = 0f, replying = 0f))
    }

    @Test
    fun `quick picks end on the last one`() {
        showDemo()

        for (picked in DoubleTapAction.entries + DoubleTapAction.Reply) {
            action = picked
            repeat(QUICK_FRAMES) { frame() }
        }
        pick(DoubleTapAction.React)

        assertRests(Frame(tap = 0f, reacted = 1f, replying = 0f))
    }

    @Test
    fun `with reduced motion a pick shows at rest at once`() {
        setAnimatorDurationScale(0f)
        showDemo()

        val frames = pick(DoubleTapAction.React)

        assertEquals(Frame(tap = 0f, reacted = 1f, replying = 0f), frames.drop(1).distinct().single())
    }

    @Test
    fun `at rest it draws no frames, and it never composes as it moves`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { DoubleTapDemo(outgoing = true, action = action, reaction = null) }
        }
        composeRule.windowFrames(FRAME_MILLIS * 2)
        assertEquals("as it opens", 0, composeRule.windowFrames(PLAY_MILLIS))

        val counter = RecompositionCounter()
        counter.start()
        // The counter knows a composable from its first recomposition on.
        action = DoubleTapAction.React
        composeRule.windowFrames(PLAY_MILLIS)
        counter.reset()
        action = DoubleTapAction.Reply
        assertTrue(composeRule.windowFrames(PLAY_MILLIS) > 1)

        val once = counter.recomposedOwnFunctions.map { it.substringAfterLast('.') }
        assertEquals("only for the pick", listOf("DoubleTapDemo", "PlayOnPick"), once.sorted())
        assertEquals("after a pick", 0, composeRule.windowFrames(PLAY_MILLIS))
    }

    /** How far each part of the demo has come in one frame. */
    private data class Frame(
        val tap: Float,
        val reacted: Float,
        val replying: Float,
    )

    private fun shown() = Frame(demo.tap, demo.reacted, demo.replying)

    private fun showDemo() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val motion = MaterialTheme.motionScheme
                demo = remember { DoubleTapMotion(action, motion) }
                PlayOnPick(demo, action)
            }
        }
        assertRests(Frame(tap = 0f, reacted = 0f, replying = 1f))
    }

    /** Picks [next] and lets the time pass that a demo may take. */
    private fun pick(next: DoubleTapAction): List<Frame> {
        action = next
        return List(FRAMES) {
            frame()
            shown()
        }
    }

    private fun assertRests(expected: Frame) =
        repeat(FRAMES) {
            assertEquals(expected, shown())
            frame()
        }

    /** The finger comes twice: from nothing to full, and back. */
    private fun assertTwoTaps(frames: List<Frame>) {
        val down = frames.map { it.tap > HALF }
        assertEquals("${frames.map { it.tap }}", 2, down.zipWithNext().count { (before, now) -> !before && now })
    }

    private fun List<Frame>.lastTap(): Int = indexOfLast { it.tap > 0f }

    private fun opened(with: DoubleTapAction): Bitmap {
        action = with
        opening++
        return picture()
    }

    private fun picture(): Bitmap {
        composeRule.waitForIdle()
        return composeRule.onRoot().captureToImage().asAndroidBitmap()
    }

    private fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private companion object {
        const val FRAME_MILLIS = 16L

        /** How long a demo may play. */
        const val PLAY_MILLIS = 1_500L
        const val FRAMES = (PLAY_MILLIS / FRAME_MILLIS).toInt()
        const val QUICK_FRAMES = 6
        const val HALF = 0.5f

        /** What a spring still moves about its end. */
        const val SETTLING = 0.01f
    }
}
