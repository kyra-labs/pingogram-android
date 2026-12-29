package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.MessageAlbum
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** A bubble's media keeps its shape for either side, both directions, large text, wide windows and in albums. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = SHAPE_WINDOW)
class OtherBubbleMediaShapeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun assertSquarePhoto(
        conversation: Int,
        isOutgoing: Boolean = false,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        val bubble = shapeBubble(ShapeKind.Photo.content(SQUARE), isOutgoing = isOutgoing)
        composeRule.showRow(bubble, conversation.dp, direction)

        val width = bubbleMediaWidth(conversation)
        assertShape(IntSize(width, width), composeRule.mediaSizes(R.string.content_open).single())
    }

    @Test
    fun `an incoming photo is square at 360 dp`() = assertSquarePhoto(360)

    @Test
    fun `an outgoing photo is square at 360 dp`() = assertSquarePhoto(360, isOutgoing = true)

    @Test
    fun `an incoming photo is square right to left`() = assertSquarePhoto(360, direction = LayoutDirection.Rtl)

    @Test
    fun `an outgoing photo is square right to left`() =
        assertSquarePhoto(360, isOutgoing = true, direction = LayoutDirection.Rtl)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `a photo's shape does not follow the font scale`() = assertSquarePhoto(360)

    @Test
    fun `on a tablet the media is 320 dp wide and as tall as its shape`() {
        composeRule.showRow(shapeBubble(ShapeKind.Video.content(WIDESCREEN)), 840.dp)

        assertShape(shapeAt(MEDIA_MAX_WIDTH, 1280, 720), composeRule.mediaSizes(R.string.content_open).single())
    }

    @Test
    fun `on a landscape phone the media is 320 dp wide and as tall as its shape`() {
        composeRule.showRow(shapeBubble(ShapeKind.Gif.content(SQUARE)), 780.dp)

        assertShape(IntSize(MEDIA_MAX_WIDTH, MEDIA_MAX_WIDTH), composeRule.mediaSizes(R.string.content_open).single())
    }

    @Test
    fun `an album's cells keep the layout's shapes at 360 dp`() {
        val items = ContentPreviewData.album(count = 4, minithumbnail = null)
        val album = MessageAlbum(id = 77, messageIds = listOf(1L, 2L, 3L, 4L).toImmutableList(), items)
        composeRule.showRow(shapeBubble(items.first(), album = album), 360.dp)
        val ratios =
            items.map {
                when (it) {
                    is MessageContent.Video -> {
                        it.video.width.toFloat() / it.video.height
                    }

                    is MessageContent.Photo -> {
                        largestPhotoSize(it.photo.sizes)!!.let { size -> size.width.toFloat() / size.height }
                    }

                    else -> {
                        error("Not in this album")
                    }
                }
            }
        // 2 dp is `sizes.mediaAlbumGap`.
        val layout = albumLayout(ratios, MEDIA_MAX_WIDTH, 2.asPx())
        val scale = bubbleMediaWidth(360).toFloat() / layout.width

        val cells = composeRule.mediaSizes(R.string.content_open)

        assertEquals(layout.cells.size, cells.size)
        layout.cells.zip(cells).forEach { (cell, size) ->
            assertTrue(
                "cell $cell scaled by $scale was $size",
                abs(size.width - cell.width * scale) <= 1 && abs(size.height - cell.height * scale) <= 1,
            )
        }
    }
}
