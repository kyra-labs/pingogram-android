package dev.kyralabs.pingogram.feature.settings.ui.chatlist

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
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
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
 * The drawn row above each side's swipe actions ([SwipeActionDemo]): still as the page opens, it plays once for a pick
 * and rests on it, whatever was picked before or while it moved, and shows it at once with reduced motion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SwipeActionDemoTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var action by mutableStateOf(SwipeAction.Read)
    private var opening by mutableIntStateOf(0)
    private lateinit var demo: SwipeDemo

    @After
    fun turnAnimationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `picking any action ends as the page opens with it, and each looks different`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                key(opening) { SwipeActionDemo(SwipeSide.End, action, enabled = true) }
            }
        }

        val pictures = SwipeAction.entries.associateWith { opened(it) }
        for (picked in SwipeAction.entries) {
            for (before in SwipeAction.entries - picked) {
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
    fun `a pick slides the row back over the old action and out again over the new one, once`() {
        showDemo()

        val frames = pick(SwipeAction.Archive)

        val change = frames.indexOfFirst { it.behind == SwipeAction.Archive }
        val back = frames.take(change).map { it.pushed }
        val out = frames.drop(change).map { it.pushed }
        assertTrue("not on its way back: $back", back.any { it in MIDWAY } && back == back.sortedDescending())
        assertEquals("changed before the row was back", 0f, out.first(), 0f)
        assertTrue("not on its way out: $out", out.any { it in MIDWAY })
        val arrived = out.indexOfFirst { it >= 1f }
        assertTrue("went back again: $out", out.drop(arrived).all { it > NEARLY_OUT })
        assertRests(SwipeAction.Archive, pushed = 1f)
    }

    @Test
    fun `for nothing the row moves a little and returns, once`() {
        showDemo()

        val frames = pick(SwipeAction.None).filter { it.behind == SwipeAction.None }.map { it.pushed }

        val turn = frames.indexOf(frames.max())
        assertEquals(1f, frames[turn], 0f)
        assertEquals(frames.take(turn).sorted(), frames.take(turn))
        assertEquals(frames.drop(turn).sortedDescending(), frames.drop(turn))
        assertRests(SwipeAction.None, pushed = 0f)
    }

    @Test
    fun `quick picks end on the last one`() {
        showDemo()

        for (picked in listOf(SwipeAction.Archive, SwipeAction.Delete, SwipeAction.None, SwipeAction.Read)) {
            action = picked
            repeat(QUICK_FRAMES) { frame() }
        }
        pick(SwipeAction.Pin)

        assertRests(SwipeAction.Pin, pushed = 1f)
    }

    @Test
    fun `picking the action the row still shows, while it leaves it, ends on it`() {
        showDemo()

        action = SwipeAction.Archive
        repeat(QUICK_FRAMES) { frame() }
        assertEquals(SwipeAction.Read, demo.behind)
        pick(SwipeAction.Read)

        assertRests(SwipeAction.Read, pushed = 1f)
    }

    @Test
    fun `with reduced motion a pick shows at rest at once`() {
        setAnimatorDurationScale(0f)
        showDemo()

        val archive = pick(SwipeAction.Archive).filter { it.behind == SwipeAction.Archive }
        val nothing = pick(SwipeAction.None).filter { it.behind == SwipeAction.None }

        assertTrue("$archive", archive.size >= FRAMES - 1 && archive.all { it.pushed == 1f })
        assertTrue("$nothing", nothing.size >= FRAMES - 1 && nothing.all { it.pushed == 0f })
    }

    @Test
    fun `at rest it draws no frames, as it opens and after a pick`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { SwipeActionDemo(SwipeSide.End, action, enabled = true) }
        }
        composeRule.windowFrames(FRAME_MILLIS * 2)
        assertEquals(0, composeRule.windowFrames(PLAY_MILLIS))

        action = SwipeAction.Mute
        assertTrue(composeRule.windowFrames(PLAY_MILLIS) > 1)
        assertEquals(0, composeRule.windowFrames(PLAY_MILLIS))
    }

    @Test
    fun `it composes again only to change what is behind the row, never as the row moves`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { SwipeActionDemo(SwipeSide.End, action, enabled = true) }
        }
        frame()
        val counter = RecompositionCounter()
        counter.start()
        // The counter knows a composable from its first recomposition on.
        action = SwipeAction.Archive
        repeat(FRAMES) { frame() }
        counter.reset()

        action = SwipeAction.Mute
        repeat(FRAMES) { frame() }

        // Once for the pick and once for the change behind the row, which the row itself does not take part in.
        val demos = counter.recomposedOwnFunctions.filter { "SwipeActionDemoKt.SwipeActionDemo" in it }
        assertEquals("${counter.recomposedOwnFunctions}", 2, demos.size)
        assertTrue(counter.recomposedOwnFunctions.none { "DemoChatRow" in it })
    }

    /** What the row covers and how far it is pushed aside in one frame. */
    private data class Frame(
        val behind: SwipeAction,
        val pushed: Float,
    )

    private fun showDemo() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val motion = MaterialTheme.motionScheme
                demo = remember { SwipeDemo(action, motion) }
                PlayOnPick(demo, action)
            }
        }
        repeat(FRAMES) {
            frame()
            assertEquals("moved as the page opened", Frame(SwipeAction.Read, 1f), Frame(demo.behind, demo.pushed))
        }
    }

    /** Picks [next] and lets the time pass that a demo may take. */
    private fun pick(next: SwipeAction): List<Frame> {
        action = next
        return List(FRAMES) {
            frame()
            Frame(demo.behind, demo.pushed)
        }
    }

    private fun assertRests(
        behind: SwipeAction,
        pushed: Float,
    ) = repeat(FRAMES) {
        assertEquals(Frame(behind, pushed), Frame(demo.behind, demo.pushed))
        frame()
    }

    private fun opened(with: SwipeAction): Bitmap {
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
        const val QUICK_FRAMES = 4
        const val NEARLY_OUT = 0.95f
        val MIDWAY = 0.3f..0.7f
    }
}
