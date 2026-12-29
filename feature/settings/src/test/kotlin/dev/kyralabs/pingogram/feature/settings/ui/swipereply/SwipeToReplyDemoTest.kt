package dev.kyralabs.pingogram.feature.settings.ui.swipereply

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
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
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
 * The drawn messages above the choices ([SwipeToReplyDemo]): still as the page opens, a pick puts the swiped message
 * back and swipes the other, once, and rests on it; with reduced motion it shows that at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SwipeToReplyDemoTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var direction by mutableStateOf(SwipeToReplyDirection.TowardEnd)
    private var opening by mutableIntStateOf(0)
    private lateinit var demo: SwipeToReplyMotion

    @After
    fun turnAnimationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `picking any direction ends as the page opens with it, and each looks different`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { key(opening) { SwipeToReplyDemo(direction) } }
        }

        val pictures = SwipeToReplyDirection.entries.associateWith { opened(it) }
        for (picked in SwipeToReplyDirection.entries) {
            for (before in SwipeToReplyDirection.entries - picked) {
                opened(before)
                direction = picked
                assertTrue("$before to $picked", picture().sameAs(pictures.getValue(picked)))
            }
        }
        val kinds = pictures.values.toList()
        for (index in kinds.indices) {
            assertFalse("direction $index", kinds.drop(index + 1).any { it.sameAs(kinds[index]) })
        }
    }

    @Test
    fun `the message slides back, the other one out, and then the circle pops and the strip comes`() {
        showDemo()

        val frames = pick(SwipeToReplyDirection.TowardStart)

        val back = frames.indexOfFirst { it.received == 0f }
        val out = frames.indexOfFirst { it.own > 0f }
        val armed = frames.indexOfFirst { it.own >= 1f }
        assertTrue("$back, $out, $armed", back in 1..out && out < armed)
        assertTrue("both were aside", frames.drop(out).all { it.received == 0f })
        val swiping = frames.subList(out, armed)
        assertTrue("the circle popped before it was far enough", swiping.all { it.popped == swiping.first().popped })
        assertTrue("the strip came before the reply", swiping.all { it.replying == 0f })
        assertRests(OwnAside)
    }

    @Test
    fun `off puts the message back and takes the strip away`() {
        showDemo()

        val frames = pick(SwipeToReplyDirection.Off)

        assertTrue("the other one moved", frames.all { it.own == 0f })
        assertRests(InPlace)
    }

    @Test
    fun `quick picks end on the last one`() {
        showDemo()

        for (picked in SwipeToReplyDirection.entries + SwipeToReplyDirection.TowardEnd) {
            direction = picked
            repeat(QUICK_FRAMES) { frame() }
        }
        pick(SwipeToReplyDirection.TowardStart)

        assertRests(OwnAside)
    }

    @Test
    fun `with reduced motion a pick shows at rest at once`() {
        setAnimatorDurationScale(0f)
        showDemo()

        val frames = pick(SwipeToReplyDirection.TowardStart)

        assertEquals(OwnAside, frames.drop(1).distinct().single())
    }

    @Test
    fun `at rest it draws no frames, and it never composes as it moves`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { PingogramTheme(dynamicColor = false) { SwipeToReplyDemo(direction) } }
        composeRule.windowFrames(FRAME_MILLIS * 2)
        assertEquals("as it opens", 0, composeRule.windowFrames(PLAY_MILLIS))

        val counter = RecompositionCounter()
        counter.start()
        // The counter knows a composable from its first recomposition on.
        direction = SwipeToReplyDirection.Off
        composeRule.windowFrames(PLAY_MILLIS)
        counter.reset()
        direction = SwipeToReplyDirection.TowardStart
        assertTrue(composeRule.windowFrames(PLAY_MILLIS) > 1)

        val once = counter.recomposedOwnFunctions.map { it.substringAfterLast('.') }
        assertEquals("only for the pick", listOf("PlayOnPick", "SwipeToReplyDemo"), once.sorted())
        assertEquals("after a pick", 0, composeRule.windowFrames(PLAY_MILLIS))
    }

    /** How far each part of the demo has come in one frame. */
    private data class Frame(
        val received: Float,
        val own: Float,
        val popped: Float,
        val replying: Float,
    )

    private fun shown() = Frame(demo.pushed(outgoing = false), demo.pushed(outgoing = true), demo.popped, demo.replying)

    private fun showDemo() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val motion = MaterialTheme.motionScheme
                demo = remember { SwipeToReplyMotion(direction, motion) }
                PlayOnPick(demo, direction)
            }
        }
        assertRests(OwnAside.copy(received = 1f, own = 0f))
    }

    /** Picks [next] and lets the time pass that a demo may take. */
    private fun pick(next: SwipeToReplyDirection): List<Frame> {
        direction = next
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

    private fun opened(with: SwipeToReplyDirection): Bitmap {
        direction = with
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
        val OwnAside = Frame(received = 0f, own = 1f, popped = 1f, replying = 1f)

        /** Without a trace of the circle, whatever size it has. */
        val InPlace = Frame(received = 0f, own = 0f, popped = 0.7f, replying = 0f)
        const val FRAME_MILLIS = 16L

        /** How long a demo may play. */
        const val PLAY_MILLIS = 1_500L
        const val FRAMES = (PLAY_MILLIS / FRAME_MILLIS).toInt()
        const val QUICK_FRAMES = 6
    }
}
