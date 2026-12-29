package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuArea
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.attach.rememberAttachMenuState
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * The bar's round upper corners (`docs/DESIGN_SYSTEM.md` §6 Composer), which nothing at its top draws past, in any
 * frame, though the bar itself cuts nothing off: the strips and the attach menu as they come, scroll, go and are under
 * the pointer. The bar lies on [BEHIND], whose lack of green the bar's shadow keeps and nothing of the bar has.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h400dp-xhdpi", fontScale = 2f)
class ComposerBarCornersTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var reply by mutableStateOf<ComposerBar?>(null)
    private var link by mutableStateOf<ComposerLinkStrip?>(null)
    private lateinit var menu: AttachMenuState
    private lateinit var shape: BarShape

    @Test
    fun `the strips keep inside them as they come and go`() {
        setBar()

        everyFrame("reply comes") { reply = REPLY }
        everyFrame("reply goes") { reply = null }
        everyFrame("link comes") { link = LINK }
        everyFrame("reply comes over it") { reply = REPLY }
        everyFrame("both go") {
            reply = null
            link = null
        }
    }

    @Test
    fun `the attach menu keeps inside them as it opens, scrolled and as it closes`() {
        setBar()

        everyFrame("menu opens") { menu.open() }
        scrollMenu(by = 1000.dp)
        assertCornersClear("scrolled")
        everyFrame("menu closes") { menu.close() }
    }

    @Test
    fun `the scrolled menu keeps inside them as a strip above it comes and goes`() {
        setBar()
        everyFrame("menu opens") { menu.open() }
        scrollMenu(by = 1000.dp)

        everyFrame("reply comes") { reply = REPLY }
        everyFrame("reply goes") { reply = null }
    }

    @Test
    fun `a strip, its button or an option under the pointer keeps inside them`() {
        reply = REPLY
        setBar()
        assertHighlightShows(composeRule.onNodeWithText("Ada Lovelace"))
        assertHighlightShows(composeRule.onNodeWithContentDescription("Cancel reply"))

        everyFrame("reply goes") { reply = null }
        everyFrame("menu opens") { menu.open() }
        scrollMenu(by = 40.dp)
        assertHighlightShows(composeRule.onNodeWithContentDescription("Gallery"))
    }

    /**
     * That [node]'s highlight under the pointer shows there, and not past the corners: it fills what a touch's ripple
     * can, which the test's clock does not draw.
     */
    private fun assertHighlightShows(node: SemanticsNodeInteraction) {
        composeRule.mainClock.autoAdvance = false
        val before = node.captureToImage().toPixelMap()
        node.performMouseInput { moveTo(bottomCenter - Offset(0f, 1f)) }
        everyFrame("under the pointer") { }
        val under = node.captureToImage().toPixelMap()
        assertFalse("the highlight shows", before.buffer.contentEquals(under.buffer))
    }

    private fun setBar() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                menu = rememberAttachMenuState()
                Box(Modifier.fillMaxSize().background(BEHIND), Alignment.BottomCenter) {
                    ComposerBarWithTop(
                        top = {
                            shape = it
                            BarArea(reply, onShow = {}, onClose = {}, onReplace = {})
                            LinkStripArea(link, onRemove = {})
                            AttachMenuArea(menu, AttachOption.entries.toImmutableList(), onPick = {}, it)
                        },
                        above = {},
                    ) { Spacer(Modifier.height(48.dp)) }
                }
            }
        }
        composeRule.waitForIdle()
        assertCornersClear("at rest")
    }

    private fun scrollMenu(by: Dp) {
        composeRule.mainClock.autoAdvance = true
        val pixels = with(composeRule.density) { by.toPx() }
        composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun everyFrame(
        what: String,
        change: () -> Unit,
    ) {
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread(change)
        repeat(FRAMES) { frame ->
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            assertCornersClear("$what, frame $frame")
        }
    }

    /** That every pixel past the bar's upper corners, as round as they are now, shows what is behind the bar. */
    private fun assertCornersClear(at: String) {
        val bar = composeRule.onNodeWithTag(COMPOSER_BAR_TEST_TAG).fetchSemanticsNode().boundsInRoot
        val radius = shape.radius(Size(bar.width, bar.height), composeRule.density)
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        assertTrue("$at: the bar's own color shows", pixels[bar.center.x.toInt(), bar.bottom.toInt() - 4].green > 0.5f)
        val reach = ceil(radius).toInt()
        val past =
            (0 until reach).flatMap { y -> (0 until reach).map { x -> x to y } }.filter { (x, y) ->
                hypot(radius - x - 0.5f, radius - y - 0.5f) > radius + EDGE
            }
        assertTrue("$at: there is something to look at", past.size > reach)
        val shown =
            past.count { (x, y) ->
                pixels.shows(bar.left.toInt() + x, bar.top.toInt() + y) ||
                    pixels.shows(bar.right.toInt() - 1 - x, bar.top.toInt() + y)
            }
        assertEquals("$at: pixels of the bar's content past its corners", 0, shown)
    }

    private fun PixelMap.shows(
        x: Int,
        y: Int,
    ): Boolean = this[x, y].green > NO_GREEN

    private companion object {
        val BEHIND = Color.Magenta

        /** Longer than the springs take to settle. */
        const val FRAMES = 45

        /** The corner's own smoothed edge, in pixels. */
        const val EDGE = 1f
        const val NO_GREEN = 0.01f
        val REPLY = ComposerBar.Reply(1, UiText.Plain("Ada Lovelace"), UiText.Plain("Is the meetup still on?"))
        val LINK = ComposerLinkStrip("Example", "How to bake bread at home, step by step")
    }
}
