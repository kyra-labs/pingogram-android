package dev.kyralabs.pingogram.feature.profile.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.profile.ui.HeaderPullPage.Companion.BARELY
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * The change of a header's picture, name and status from the bar to the layer behind it and back ([HeaderLayers]): not
 * a pixel of it shows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class HeaderLayersTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val pictures = HeaderPictures { _, side -> noise(side) }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the change to the layer and back shows nowhere`() = assertUnseen(page())

    @Test
    fun `it shows nowhere in the dark`() = assertUnseen(page(variant = ScreenshotVariant.Dark))

    @Test
    fun `it shows nowhere right to left`() = assertUnseen(page(header(LONG_NAME), ScreenshotVariant.Rtl))

    @Test
    @Config(fontScale = 2f)
    fun `it shows nowhere at 200 percent font`() = assertUnseen(page(header(LONG_NAME)))

    @Test
    @Config(qualifiers = EXPANDED)
    fun `it shows nowhere in the pane beside a chat`() = assertUnseen(page(header(LONG_NAME), width = PANE))

    private fun assertUnseen(page: HeaderPullPage) {
        page.show()
        val rest = page.picture()
        // Whatever the change loads anew would be missing now.
        pictures.forget()

        val lifted = page.framesOfDrag(BARELY)
        assertTrue(page.pull.isLifted)
        lifted.forEachIndexed { frame, picture -> assertSame("lifted, frame $frame", rest, picture) }

        page.drag(page.pull.way.toFloat())
        assertFalse(rest.sameAs(page.picture()))
        page.drag(-page.pull.way.toFloat())
        assertTrue(page.pull.isLifted)
        assertSame("on its way back", rest, page.picture())

        val dropped = page.framesOfDrag(-1f)
        assertFalse(page.pull.isLifted)
        dropped.forEachIndexed { frame, picture -> assertSame("back at rest, frame $frame", rest, picture) }
    }

    private fun assertSame(
        state: String,
        expected: Bitmap,
        actual: Bitmap,
    ) {
        if (expected.sameAs(actual)) return
        val off =
            (0 until expected.height).flatMap { y ->
                (0 until expected.width).filter { expected.getPixel(it, y) != actual.getPixel(it, y) }.map { it to y }
            }
        val (columns, rows) = off.map { it.first } to off.map { it.second }
        val where = "x ${columns.min()}..${columns.max()}, y ${rows.min()}..${rows.max()}"
        throw AssertionError("$state: ${off.size} pixels differ, $where")
    }

    private fun page(
        header: ProfileHeader = header(),
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        width: Dp = Dp.Infinity,
    ): HeaderPullPage {
        pictures.small.complete(Unit)
        pictures.big.complete(Unit)
        return HeaderPullPage(composeRule, header, variant, width)
    }

    private fun header(name: String = "Ada Lovelace") =
        ProfilePreviewData.content.header.copy(
            name = UiText.Plain(name),
            photo = pictures.photo.copy(id = 1),
            isVerified = true,
            isPremium = true,
            warning = ProfileWarning.Scam,
        )

    /** A color of its own for each pixel, so a picture that is a pixel off, or drawn at another size, differs. */
    private fun noise(side: Int): Bitmap {
        val random = Random(side)
        val colors = IntArray(side * side) { Color.BLACK or random.nextInt() }
        return Bitmap.createBitmap(colors, side, side, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        const val LONG_NAME = "Wilhelmina Featherstonehaugh-Cholmondeley"

        /** The info page's pane beside a chat. */
        val PANE = 412.dp
    }
}
