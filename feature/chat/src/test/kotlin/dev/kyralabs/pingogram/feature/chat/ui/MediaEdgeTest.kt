package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Where a bubble's media meets its header above and its caption below, the container painted around the media
 * ([backgroundAroundMedia]) and the media meet on the same pixel row: no hairline of what lies behind the bubble shows
 * between them, also at a density where the bubble's dp sizes fall between pixels (2.625×). The bubble is drawn over
 * two backdrops; every pixel along those edges, and in an album's gaps, is the same over both.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class MediaEdgeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var backdrop by mutableStateOf(Color.Red)

    @Test
    fun `a photo meets its header and its caption without a line between them`() {
        val photo =
            ContentPreviewData
                .photo(minithumbnail = null)
                .copy(caption = FormattedText(CAPTION, persistentListOf()))
        assertNothingShowsThrough(bubble(photo, UiText.resource(UiR.string.preview_photo), album = null))
    }

    @Test
    fun `an album meets its header and its caption, and fills its gaps, without a line`() {
        val items = ContentPreviewData.album(count = ALBUM_SIZE.toInt(), minithumbnail = null)
        val album = MessageAlbum(id = 77, messageIds = (1L..ALBUM_SIZE).toList().toImmutableList(), items)
        assertNothingShowsThrough(bubble(items.first(), UiText.Plain(CAPTION), album))
    }

    /**
     * Shows [bubble] over a red and then a blue backdrop, and asserts that every pixel from just above its media to
     * just below it, away from the bubble's sides, is the same over both.
     */
    private fun assertNothingShowsThrough(bubble: ChatItem.Bubble) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val jump = remember { MessageJumpState() }
                val resources = rememberBubbleResources(jump, MessageShortcuts())
                Box(Modifier.fillMaxSize().background(backdrop)) {
                    MessageBubbleRow(bubble, fileState = null, Playback.Stopped, resources, onEvent = {})
                }
            }
        }
        composeRule.waitForIdle()
        val media = mediaBounds()
        val overRed = composeRule.onRoot().captureToImage().toPixelMap()
        backdrop = Color.Blue
        composeRule.waitForIdle()
        val overBlue = composeRule.onRoot().captureToImage().toPixelMap()

        val inset = with(composeRule.density) { SIDE_INSET.roundToPx() }
        val columns = (media.left.toInt() + inset) until (media.right.toInt() - inset)
        val rows = (media.top.toInt() - ROWS_AROUND)..(media.bottom.toInt() + ROWS_AROUND)
        val through = rows.flatMap { y -> columns.filter { x -> overRed[x, y] != overBlue[x, y] }.map { x -> x to y } }
        assertEquals("The screen's density", DENSITY, composeRule.density.density)
        assertTrue(
            "The backdrop shows through at ${through.take(SHOWN)} (media $media, ${through.size} pixels)",
            through.isEmpty(),
        )
        assertDiffers(overRed, overBlue, media)
    }

    /** The bounds of the bubble's media: its photo, or all of an album's items. */
    private fun mediaBounds(): Rect {
        val photo = composeRule.activity.getString(UiR.string.preview_photo)
        val video = composeRule.activity.getString(UiR.string.preview_video)
        val items =
            composeRule
                .onAllNodes(
                    hasContentDescription(photo) or hasContentDescription(video, substring = true),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
        return items.map { it.boundsInRoot }.reduce { all, item ->
            Rect(
                minOf(all.left, item.left),
                minOf(all.top, item.top),
                maxOf(all.right, item.right),
                maxOf(all.bottom, item.bottom),
            )
        }
    }

    /** The captures do differ beside the bubble: the backdrop did change between them. */
    private fun assertDiffers(
        overRed: PixelMap,
        overBlue: PixelMap,
        media: Rect,
    ) {
        val y = media.center.y.toInt()
        val x = (media.right.toInt() + overRed.width) / 2
        assertTrue("The backdrop did not change beside the bubble", overRed[x, y] != overBlue[x, y])
    }

    private fun bubble(
        content: MessageContent,
        label: UiText,
        album: MessageAlbum?,
    ): ChatItem.Bubble =
        ChatPreviewData.bubble(
            id = MESSAGE,
            text = CAPTION,
            time = "8:45 PM",
            sender = ChatPreviewData.ada,
            senderId = 7,
            groupChat = true,
            content = content,
            contentLabel = label,
            album = album,
        )

    private companion object {
        const val MESSAGE = 26L
        const val ALBUM_SIZE = 4L
        const val CAPTION = "The pier at dawn"

        /** Rows checked above and below the media: into the header and the caption. */
        const val ROWS_AROUND = 3
        const val SHOWN = 8

        /** 420 dpi: most dp sizes fall between pixels. */
        const val DENSITY = 2.625f

        /** Clear of the bubble's rounded corners and the soft edges at its sides. */
        val SIDE_INSET = 32.dp
    }
}
