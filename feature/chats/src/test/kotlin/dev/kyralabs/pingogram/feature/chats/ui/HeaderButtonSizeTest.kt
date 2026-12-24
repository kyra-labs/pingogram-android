package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.feature.chats.navigation.HeaderPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The size a Chats header button is drawn at while its page grows out of it and shrinks back into it
 * (`docs/DESIGN_SYSTEM.md` §5), frame by frame: the button's own, not its touch height. It leaves its resting size
 * with the page and comes back to it once, to the pixel, never below it and with no jump where the sharing ends.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class HeaderButtonSizeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val header by lazy { HeaderButtonScaffold(composeRule) }

    @Before
    fun animationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `closing Mentions & replies, its chip shrinks to its size and stays there`() =
        closes(HeaderPage.Mentions)

    @Test
    fun `closing Catch-up, its button shrinks to its size and stays there`() = closes(HeaderPage.CatchUp)

    @Test
    fun `closing Drafts, its chip shrinks to its size and stays there`() = closes(HeaderPage.Drafts)

    @Test
    fun `closing Unanswered, its chip shrinks to its size and stays there`() = closes(HeaderPage.Unanswered)

    @Test
    fun `closing Downloads, its chip shrinks to its size and stays there`() = closes(HeaderPage.Downloads)

    @Test
    fun `right to left, a closing page's chip and button stay at their size`() {
        header.show(ScreenshotVariant.Rtl)

        opensAndCloses(HeaderPage.Mentions)
        opensAndCloses(HeaderPage.CatchUp)
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at the largest font, a closing page's chip and button stay at their size`() {
        header.show()

        opensAndCloses(HeaderPage.Mentions)
        opensAndCloses(HeaderPage.CatchUp)
    }

    @Test
    fun `opening, a chip and the Catch-up button grow from their size`() {
        header.show()

        CHIP_AND_BUTTON.forEach { page ->
            val rest = header.atRest(page)

            val sizes = assertGrowsFrom(rest, header.open(page), page)

            // Both ways in the same frame: taller in the first, it would have jumped to its touch height.
            val widens = sizes.indexOfFirst { it.width != rest.width }
            assertEquals("$page: $sizes", widens, sizes.indexOfFirst { it.height != rest.height })
            header.close(page)
        }
    }

    @Test
    fun `going back while the page still opens ends at the button's size`() {
        header.show()

        CHIP_AND_BUTTON.forEach { page ->
            val rest = header.atRest(page)
            header.open(page, frames = STILL_OPENING)

            assertShrinksTo(rest, header.close(page), page)
        }
    }

    @Test
    fun `a back gesture that finishes ends at the button's size`() {
        header.show()

        CHIP_AND_BUTTON.forEach { page ->
            val rest = header.atRest(page)
            header.open(page)

            val frames = header.startGesture(page, reached = 0.4f) + header.finishGesture(page)

            assertShrinksTo(rest, frames, page)
        }
    }

    @Test
    fun `a back gesture that is cancelled never draws the button below its size`() {
        header.show()

        CHIP_AND_BUTTON.forEach { page ->
            val rest = header.atRest(page)
            header.open(page)

            // Far enough that the spring has passed the button's size and swung back.
            val held = header.startGesture(page, reached = 1f)
            val back = header.cancelGesture(page)

            assertShrinksTo(rest, held, page)
            assertGrowsFrom(rest, back, page)
            header.close(page)
        }
    }

    @Test
    fun `with reduced motion nothing is shared and the button keeps its size`() {
        header.show()
        val rest = CHIP_AND_BUTTON.associateWith(header::atRest)
        setAnimatorDurationScale(0f)
        header.play(HeaderPage.Mentions)

        CHIP_AND_BUTTON.forEach { page ->
            val frames = header.open(page) + header.close(page)

            assertEquals("$page", setOf(rest[page]), frames.mapNotNull { it.size }.toSet())
        }
    }

    @Test
    fun `the buttons are 32 dp high and take touches over 48 dp`() {
        header.show()

        HeaderPage.entries.forEach { page ->
            header.button(page).assertTouchHeightIsEqualTo(48.dp)
            assertEquals("$page", with(composeRule.density) { 32.dp.roundToPx() }, header.atRest(page).height)
        }
    }

    private fun closes(page: HeaderPage) {
        header.show()

        opensAndCloses(page)
    }

    private fun opensAndCloses(page: HeaderPage) {
        header.scrollTo(page)
        val rest = header.atRest(page)
        header.open(page)

        assertShrinksTo(rest, header.close(page), page)
    }

    /** Over [frames] the button shrinks from its page's size to [rest], and from there stays, sharing or not. */
    private fun assertShrinksTo(
        rest: IntSize,
        frames: List<ButtonFrame>,
        page: HeaderPage,
    ) {
        val shown = frames.filter { it.size != null }
        val sizes = shown.mapNotNull { it.size }
        val heights = "$page, resting at $rest, was drawn $sizes"
        assertTrue("Shared its bounds: $heights", sizes.first().height > 2 * rest.height)
        assertTrue("Only shrank: $heights", sizes.zipWithNext().all { (before, after) -> before.holds(after) })
        assertTrue("Never below its size: $heights", sizes.all { it.holds(rest) })
        val arrived = sizes.indexOf(rest)
        assertTrue("Came to its size: $heights", arrived >= 0)
        assertTrue("Came to its size before its page left: $heights", shown[arrived].pageShows)
        // The page stays a frame longer than the sharing, so a jump at its end shows as a step longer than those before.
        val steps = sizes.zipWithNext { before, after -> before.height - after.height }.take(arrived)
        assertTrue("Came to its size without a jump: $heights", steps.last() <= steps.dropLast(1).takeLast(STEPS).max())
        assertEquals("Stayed at its size: $heights", listOf(rest), sizes.drop(arrived).distinct())
    }

    /** Over [frames] the button grows from [rest] with its page, never drawn below it; its sizes on the way. */
    private fun assertGrowsFrom(
        rest: IntSize,
        frames: List<ButtonFrame>,
        page: HeaderPage,
    ): List<IntSize> {
        // At the end the page's spring swings past the window, and the sharing is over a frame before the list goes.
        val sizes = frames.mapNotNull { it.size }.takeWhile { !it.holds(header.window) }.dropLastWhile { it == rest }
        val heights = "$page, resting at $rest, was drawn $sizes"
        assertTrue("Grew with its page: $heights", sizes.last().height > header.window.height * MOST)
        assertEquals("Left from its size: $heights", rest, sizes.first())
        assertTrue("Only grew: $heights", sizes.zipWithNext().all { (before, after) -> after.holds(before) })
        return sizes
    }

    /** Whether [other] is no larger than this either way. */
    private fun IntSize.holds(other: IntSize) = other.width <= width && other.height <= height

    private companion object {
        /** One of the assist chips, which are all built alike, and Catch-up's button. */
        val CHIP_AND_BUTTON = listOf(HeaderPage.Mentions, HeaderPage.CatchUp)

        /** The steps to compare the last one with: a finger's are not all alike. */
        const val STEPS = 3

        /** Frames into the way in, at which the page is about half as high as the window. */
        const val STILL_OPENING = 10

        /** A cancelled gesture gives the page back all but the little it had shrunk by in its first frame. */
        const val MOST = 0.9f
    }
}

/** A tall phone, as the bug was seen on: over so long a way the spring swings back furthest. */
private const val PHONE = "w411dp-h832dp-xxhdpi"
