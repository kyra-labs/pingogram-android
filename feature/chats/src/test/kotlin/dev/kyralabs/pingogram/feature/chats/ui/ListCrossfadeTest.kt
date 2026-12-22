package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.StateCrossfade
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ListCrossfade] fades as `StateCrossfade` does, frame by frame, and draws neither side into a buffer first: what a
 * drawing covers shows through it on the way ([ChatListStartFadeTest] checks the chat list's own).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ListCrossfadeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var second by mutableStateOf(false)

    @Test
    fun `the content that comes fades without a buffer`() {
        val frames = fade { isSecond, fade -> if (isSecond) Covered(fade) else Box(fade.size(SIDE)) }

        assertTrue("the red never showed: $frames", frames.any { it.showsRed() })
        assertEquals(Color.Black, frames.last())
    }

    @Test
    fun `the content that goes fades without a buffer`() {
        val frames = fade { isSecond, fade -> if (isSecond) Box(fade.size(SIDE)) else Covered(fade) }

        assertTrue("the red never showed: $frames", frames.any { it.showsRed() })
        assertEquals(Color.White, frames.last())
    }

    @Test
    fun `a content that fades as one never shows what it covers`() {
        val frames =
            fade(fadesAsOne = true) { isSecond, fade -> if (isSecond) Covered(fade) else Box(fade.size(SIDE)) }

        assertTrue("the red showed: $frames", frames.none { it.showsRed() })
        assertTrue("it never faded: $frames", frames.any { it.green in PARTLY })
        assertEquals(Color.Black, frames.last())
    }

    @Test
    fun `both sides fade as StateCrossfade's do in every frame, and the old one leaves with it`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Row(Modifier.testTag(SCENE).background(Color.White)) {
                    StateCrossfade(second) { Box(Modifier.testTag(side(it)).size(SIDE).background(color(it))) }
                    ListCrossfade(second, { it }, fadesAsOne = { false }, label = "list") { isSecond, fade ->
                        Box(fade.testTag(side(isSecond)).size(SIDE).background(color(isSecond)))
                    }
                }
            }
        }
        start()

        val counts = mutableListOf<Int>()
        val pairs =
            List(FRAMES) {
                val pixels = nextFrame()
                counts += composeRule.onAllNodesWithTag(side(isSecond = false)).fetchSemanticsNodes().size
                pixels[pixels.width / 4, pixels.height / 2] to pixels[pixels.width * 3 / 4, pixels.height / 2]
            }

        pairs.forEachIndexed { frame, (expected, actual) ->
            assertEquals("frame $frame, red", expected.red, actual.red, ROUNDING)
            assertEquals("frame $frame, blue", expected.blue, actual.blue, ROUNDING)
        }
        assertTrue("it never faded: $pairs", pairs.any { (_, actual) -> actual.green in PARTLY })
        assertTrue("one left before the other: $counts", counts.none { it == 1 })
        assertEquals("the old contents stay", 0, counts.last())
    }

    /** The centre of a crossfade of [content] on white, in each frame from its first content to its second. */
    private fun fade(
        fadesAsOne: Boolean = false,
        content: @Composable (isSecond: Boolean, fade: Modifier) -> Unit,
    ): List<Color> {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Box(Modifier.testTag(SCENE).size(SIDE).background(Color.White)) {
                    ListCrossfade(second, { it }, { fadesAsOne }, label = "list", content = content)
                }
            }
        }
        start()
        return List(FRAMES) { nextFrame().let { it[it.width / 2, it.height / 2] } }
    }

    private fun start() {
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        second = true
    }

    private fun nextFrame(): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        return composeRule.onNodeWithTag(SCENE).captureToImage().toPixelMap()
    }

    /** Black over red: the red shows only where the black over it is translucent on its own. */
    @Composable
    private fun Covered(modifier: Modifier) = Box(modifier.size(SIDE).background(Color.Red).background(Color.Black))

    private fun Color.showsRed() = red - green > SHOWN

    private fun side(isSecond: Boolean) = if (isSecond) "second" else "first"

    private fun color(isSecond: Boolean) = if (isSecond) Color.Black else Color.Blue

    private companion object {
        const val SCENE = "scene"
        val SIDE = 48.dp

        /** Enough for the default effects spring to settle. */
        const val FRAMES = 40
        const val SHOWN = 0.1f
        val PARTLY = 0.1f..0.9f

        /** A buffer rounds each color to 8 bits once more; a frame of the fade moves it by ten times as much. */
        const val ROUNDING = 0.012f
    }
}
