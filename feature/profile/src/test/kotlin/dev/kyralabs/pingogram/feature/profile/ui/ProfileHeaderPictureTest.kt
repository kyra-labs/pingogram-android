package dev.kyralabs.pingogram.feature.profile.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * How a header's picture gets sharp ([ProfileHeaderPicture]): the photo's small file is all red here, its big one all
 * blue and the page green, so the middle pixel says what shows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfileHeaderPictureTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val pictures = HeaderPictures { fileId, side -> plain(if (fileId == HeaderPictures.BIG) BIG else SMALL, side) }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf(true)

    @Test
    fun `both sizes are decoded at the size they are drawn at`() {
        show()

        val side =
            composeRule
                .onNodeWithTag(PAGE)
                .fetchSemanticsNode()
                .size.width
        assertEquals(mapOf(HeaderPictures.SMALL to side, HeaderPictures.BIG to side), pictures.asked)
    }

    @Test
    fun `the big size fades in over the small one with nothing else shining through`() {
        pictures.small.complete(Unit)
        show()
        assertEquals(SMALL, middle())

        composeRule.mainClock.autoAdvance = false
        pictures.big.complete(Unit)
        val frames =
            List(FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                middle()
            }

        frames.forEach { pixel ->
            val color = Color(pixel)
            assertEquals("green in ${pixel.toHexString()}", 0f, color.green, TOLERANCE)
            assertEquals("a gap in ${pixel.toHexString()}", 1f, color.red + color.blue, TOLERANCE)
        }
        assertTrue("no fade in $frames", frames.any { it != SMALL && it != BIG })
        assertEquals(BIG, frames.last())
    }

    @Test
    fun `the small size stays where the big one cannot be loaded`() {
        pictures.small.complete(Unit)
        pictures.big.completeExceptionally(IOException("offline"))

        show()

        assertEquals(SMALL, middle())
    }

    @Test
    fun `a picture in memory shows at once`() {
        pictures.small.complete(Unit)
        pictures.big.complete(Unit)
        show()
        shown = false
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        shown = true
        val frames =
            List(FIRST_FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                middle()
            }

        // The page alone until the picture is composed, then never anything but the big size.
        assertEquals(listOf(BIG), frames.filter { it != EMPTY }.distinct())
    }

    @Test
    fun `screen readers find one image, named after the person`() {
        pictures.small.complete(Unit)
        show()

        composeRule
            .onNodeWithContentDescription("Profile photo of Ada Lovelace")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
    }

    private fun show() {
        val header = ProfilePreviewData.content.header.copy(photo = pictures.photo)
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                Box(Modifier.size(MaterialTheme.sizes.avatarProfile).background(Color(EMPTY)).testTag(PAGE)) {
                    if (shown) ProfileHeaderPicture(header, "Ada Lovelace", CircleShape)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun middle(): Int {
        val bitmap = composeRule.onNodeWithTag(PAGE).captureToImage().asAndroidBitmap()
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    }

    private fun plain(
        color: Int,
        side: Int,
    ): Bitmap = createBitmap(side, side).apply { eraseColor(color) }

    private companion object {
        const val PAGE = "page"
        val SMALL = Color.Red.toArgb()
        val BIG = Color.Blue.toArgb()
        val EMPTY = Color.Green.toArgb()

        /** Enough for the default effects spring to come to rest. */
        const val FRAMES = 40
        const val FIRST_FRAMES = 4

        /** Two steps of an 8-bit color channel. */
        const val TOLERANCE = 2f / 255f
    }
}
