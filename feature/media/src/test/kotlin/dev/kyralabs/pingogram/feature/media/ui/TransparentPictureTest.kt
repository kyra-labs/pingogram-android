package dev.kyralabs.pingogram.feature.media.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The checks behind the transparent parts of a picture: where they show, and what a sharp square does to them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransparentPictureTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    private val page by lazy { TransparentPicturePage(composeRule) }

    private fun filled(color: Int): Bitmap = createBitmap(SIDE, SIDE).apply { eraseColor(color) }

    private fun screen(): Bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()

    /** The colors on the line across the middle of the screen. */
    private fun Bitmap.middleRow(): List<Int> = (0 until width).map { this[it, height / 2] }

    private fun assertSameColors(
        expected: List<Int>,
        actual: List<Int>,
    ) {
        expected.zip(actual).forEachIndexed { x, (before, after) ->
            val far = channels(before).zip(channels(after)).maxOf { (a, b) -> abs(a - b) }
            assertTrue("at $x: ${Integer.toHexString(before)} became ${Integer.toHexString(after)}", far <= ROUNDING)
        }
    }

    private fun channels(color: Int) = listOf(Color.red(color), Color.green(color), Color.blue(color))

    @Test
    fun `nothing of a picture leaves only the two checks, and black around it`() {
        page.show(filled(Color.TRANSPARENT), folder.newFile("empty.png"))

        val screen = screen()

        assertEquals(setOf(CHECK_LIGHT, CHECK_DARK), screen.middleRow().toSet())
        assertEquals(Color.BLACK, screen[screen.width / 2, screen.height / 8])
    }

    @Test
    fun `the checks keep their size on the screen while the picture is zoomed`() {
        page.show(filled(Color.TRANSPARENT), folder.newFile("empty.png"))
        val atRest = longestRun(screen().middleRow())

        page.zoomIn()
        page.settle()

        assertEquals(atRest, longestRun(screen().middleRow()))
    }

    /** The most pixels in a row of one color. */
    private fun longestRun(row: List<Int>): Int {
        var longest = 0
        var run = 0
        row.forEachIndexed { x, color ->
            run = if (x > 0 && row[x - 1] == color) run + 1 else 1
            longest = maxOf(longest, run)
        }
        return longest
    }

    @Test
    fun `a half transparent part looks the same before and after its sharp square arrives`() {
        page.show(filled(Color.argb(0x80, 0x20, 0x60, 0xC0)), folder.newFile("half.png"))
        page.zoomIn()
        val before = screen().middleRow()
        assertTrue("the checks don't show through it", checksOnScreen() > ROUNDING)

        assertTrue("no square was read", page.settle() > 0)

        assertSameColors(before, screen().middleRow())
    }

    /** How far apart the checks are on the middle line: 0 where there are none, as on the page's flat placeholder. */
    private fun checksOnScreen(): Int = screen().middleRow().map(Color::red).let { it.max() - it.min() }

    /** [checksOnScreen] in each frame while [picture] fades in. */
    private fun checksWhileFadingIn(picture: Bitmap): List<Int> {
        composeRule.mainClock.autoAdvance = false
        page.show(picture, folder.newFile("fading.png"))
        return List(FADING_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            checksOnScreen()
        }
    }

    @Test
    fun `the checks fade in with the picture`() {
        val checks = checksWhileFadingIn(filled(Color.TRANSPARENT))

        val whole = Color.red(CHECK_LIGHT) - Color.red(CHECK_DARK)
        assertEquals("not from nothing to all of them: $checks", 0 to whole, checks.first() to checks.last())
        assertTrue("no step in between: $checks", checks.any { it in 1 until whole })
        assertEquals("not steadily: $checks", checks.sorted(), checks)
    }

    @Test
    fun `an opaque picture that could have transparent parts never shows the checks, not even as it fades in`() {
        val checks = checksWhileFadingIn(filled(Color.BLACK))

        assertTrue("the checks shone through: $checks", checks.all { it <= ROUNDING })
    }

    private companion object {
        const val SIDE = 900
        const val ROUNDING = 2
        const val FADING_FRAMES = 60
        const val CHECK_LIGHT = 0xFFF1F1F5.toInt()
        const val CHECK_DARK = 0xFFD3D4DA.toInt()
    }
}
