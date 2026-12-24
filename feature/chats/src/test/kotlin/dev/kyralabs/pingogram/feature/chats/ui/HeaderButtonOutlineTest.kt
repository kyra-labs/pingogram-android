package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.HeaderPage
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * A Chats header button as its page closes into it (`docs/DESIGN_SYSTEM.md` §5), by its pixels: whole in every frame
 * from where it is back at its size, also while the shared bounds are smaller than it. And its touches, which reach
 * past what it draws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h832dp-xhdpi")
class HeaderButtonOutlineTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val header by lazy { HeaderButtonScaffold(composeRule) }

    @Before
    fun animationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `a chip's outline is whole while its page's bounds are smaller than it`() = staysWhole(HeaderPage.Mentions)

    @Test
    fun `the Catch-up button is whole while its page's bounds are smaller than it`() = staysWhole(HeaderPage.CatchUp)

    @Test
    fun `a touch above the drawn chip still opens its page`() {
        header.show()

        header.button(HeaderPage.Mentions).performTouchInput { click(Offset(centerX, -TOUCH_BEYOND.toPx())) }
        header.play(HeaderPage.Mentions)

        composeRule.onNodeWithTag(HeaderPage.Mentions.name).assertExists()
    }

    @Test
    fun `a long press on Mentions & replies, also above the drawn chip, opens its menu`() {
        header.show()
        composeRule.mainClock.autoAdvance = true

        header.button(HeaderPage.Mentions).performTouchInput { longClick(Offset(centerX, -TOUCH_BEYOND.toPx())) }

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.mentions_mark_all_as_read)).assertExists()
    }

    private fun staysWhole(page: HeaderPage) {
        header.show(inked = true)
        val rest = header.frame(page)
        val size = checkNotNull(rest.size)
        val whole = ink(rest, size)
        header.open(page)

        val inks = mutableListOf<Double>()
        header.close(page) { frame -> if (frame.size == size && frame.pageShows) inks += ink(frame, size) / whole }

        assertTrue("$page was at its size for ${inks.size} frames while its bounds were shared", inks.size >= AT_REST)
        assertTrue("$page, beside its $whole at rest, drew $inks", inks.all { it in WHOLE })
    }

    /** How much of the buttons' own color ([INK]) shows where [frame]'s button is, and a little around it. */
    private fun ink(
        frame: ButtonFrame,
        size: IntSize,
    ): Double {
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val margin = with(composeRule.density) { MARGIN.roundToPx() }
        val left = frame.position.x.roundToInt() - margin
        val top = frame.position.y.roundToInt() - margin
        // What the header itself has of it, being tinted, is no ink.
        val header = pixels.inkAt(left, top)
        var sum = 0.0
        for (y in top until top + size.height + 2 * margin) {
            for (x in left until left + size.width + 2 * margin) sum += pixels.inkAt(x, y) - header
        }
        return sum
    }

    private fun PixelMap.inkAt(
        x: Int,
        y: Int,
    ): Double = this[x, y].let { (it.red + it.blue) / 2.0 - it.green }

    private companion object {
        /** Past the 32 dp a chip draws, within the 48 dp its touches reach. */
        val TOUCH_BEYOND = 6.dp

        /** Less than the room between two chips. */
        val MARGIN = 3.dp

        /** The frames the spring spends past the button's size, at the least. */
        const val AT_REST = 10

        /** As much as at rest, but for what the half pixels its bounds move by round away. */
        val WHOLE = 0.95..1.05
    }
}
