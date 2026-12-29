package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.domain.model.PollMedia
import dev.kyralabs.pingogram.core.domain.model.RichBlock
import dev.kyralabs.pingogram.core.domain.model.RichCaption
import dev.kyralabs.pingogram.core.domain.model.RichMessage
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.content.PhotoRequestRecorder.AskedImage
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which file, and at what size, a rich message's or a poll's photo is asked for, on phones and on a tablet. */
@RunWith(RobolectricTestRunner::class)
class EmbeddedMediaRequestTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val recorder = PhotoRequestRecorder()

    @Before
    fun recordRequests() = recorder.install(composeRule.activity)

    @After
    fun stopRecording() = recorder.uninstall()

    @Test
    @Config(qualifiers = PHONE_360)
    fun `a rich square photo at 360 dp is asked for at 320 dp`() = assertRichPhone(360, SQUARE_PHOTO, 960)

    @Test
    @Config(qualifiers = PHONE_411)
    fun `a rich square photo at 411 dp is asked for at 320 dp`() = assertRichPhone(411, SQUARE_PHOTO, 960)

    @Test
    @Config(qualifiers = PHONE_360)
    fun `a rich 16 by 9 photo at 360 dp is asked for at 320 dp`() = assertRichPhone(360, WIDE_PHOTO, 540)

    @Test
    @Config(qualifiers = PHONE_411)
    fun `a rich 16 by 9 photo at 411 dp is asked for at 320 dp`() = assertRichPhone(411, WIDE_PHOTO, 540)

    @Test
    @Config(qualifiers = TABLET_840)
    fun `a rich square photo at 840 dp is asked for at its laid-out size`() = assertRichTablet(SQUARE_PHOTO)

    @Test
    @Config(qualifiers = TABLET_840)
    fun `a rich 16 by 9 photo at 840 dp is asked for at its laid-out size`() = assertRichTablet(WIDE_PHOTO)

    @Test
    @Config(qualifiers = TABLET_840)
    fun `a rich very tall photo at 840 dp is asked for at its laid-out size`() = assertRichTablet(TALL_PHOTO)

    @Test
    @Config(qualifiers = PHONE_360)
    fun `a poll square photo at 360 dp is asked for at 320 dp`() = assertPoll(360, SQUARE_PHOTO, 960)

    @Test
    @Config(qualifiers = PHONE_411)
    fun `a poll square photo at 411 dp is asked for at 320 dp`() = assertPoll(411, SQUARE_PHOTO, 960)

    @Test
    @Config(qualifiers = TABLET_840)
    fun `a poll square photo at 840 dp is asked for at 320 dp`() = assertPoll(840, SQUARE_PHOTO, 960)

    @Test
    @Config(qualifiers = PHONE_360)
    fun `a poll 16 by 9 photo at 360 dp is asked for at 320 dp`() = assertPoll(360, WIDE_PHOTO, 540)

    @Test
    @Config(qualifiers = PHONE_411)
    fun `a poll 16 by 9 photo at 411 dp is asked for at 320 dp`() = assertPoll(411, WIDE_PHOTO, 540)

    @Test
    @Config(qualifiers = TABLET_840)
    fun `a poll 16 by 9 photo at 840 dp is asked for at 320 dp`() = assertPoll(840, WIDE_PHOTO, 540)

    @Test
    @Config(qualifiers = TABLET_840)
    fun `a rich photo under a spoiler at 840 dp is not asked for`() {
        show(rich(SQUARE_PHOTO, hasSpoiler = true), 840)

        val box = composeRule.mediaSizes(R.string.content_open).single()
        assertTrue("the box, $box, should be wider than 320 dp", box.width > MEDIA_MAX_WIDTH)
        assertEquals(emptyList<AskedImage>(), recorder.requests)
    }

    @Test
    @Config(qualifiers = PHONE_360)
    fun `a rich photo at 360 dp is asked for in the first frame`() = assertAskedInFirstFrame(360)

    @Test
    @Config(qualifiers = PHONE_411)
    fun `a rich photo at 411 dp is asked for in the first frame`() = assertAskedInFirstFrame(411)

    private fun show(
        content: MessageContent,
        conversation: Int,
    ) = composeRule.showRow(shapeBubble(content), conversation.dp)

    private fun assertRichPhone(
        conversation: Int,
        photo: Photo,
        height: Int,
    ) {
        show(rich(photo), conversation)

        val box = composeRule.mediaSizes(R.string.content_open).single()
        assertTrue("the box, $box, should be narrower than 320 dp", box.width < MEDIA_MAX_WIDTH)
        assertTodaysRequest(photo, box, height)
    }

    private fun assertPoll(
        conversation: Int,
        photo: Photo,
        height: Int,
    ) {
        val poll = ContentPreviewData.poll(voted = false).copy(media = PollMedia.Photo(photo))
        show(poll, conversation)

        val box = composeRule.mediaSizes(R.string.poll_open_photo).single()
        assertTrue("the box, $box, should be no wider than 320 dp", box.width <= MEDIA_MAX_WIDTH)
        assertTodaysRequest(photo, box, height)
    }

    /** One request, 320 dp wide and [height] px tall, for the 1280 px file. */
    private fun assertTodaysRequest(
        photo: Photo,
        box: IntSize,
        height: Int,
    ) {
        assertEquals(FILE_1280, selectPhotoSize(photo.sizes, MEDIA_MAX_WIDTH, height)?.file?.id)
        assertEquals(
            "requests for a box of $box",
            listOf(AskedImage(FILE_1280, MEDIA_MAX_WIDTH, height)),
            recorder.requests,
        )
    }

    private fun assertRichTablet(photo: Photo) {
        show(rich(photo), 840)

        val box = composeRule.mediaSizes(R.string.content_open).single()
        assertTrue("the box, $box, should be wider than 320 dp", box.width > MEDIA_MAX_WIDTH)
        val covering = selectPhotoSize(photo.sizes, box.width, box.height)?.file?.id
        assertEquals("the fixture's file for the box $box", FILE_2560, covering)
        assertEquals(
            "requests for a box of $box",
            listOf(AskedImage(FILE_2560, box.width, box.height)),
            recorder.requests,
        )
    }

    private fun assertAskedInFirstFrame(conversation: Int) {
        composeRule.mainClock.autoAdvance = false
        val start = composeRule.mainClock.currentTime

        show(rich(SQUARE_PHOTO), conversation)

        assertEquals("the clock moved", start, composeRule.mainClock.currentTime)
        assertEquals(listOf(AskedImage(FILE_1280, MEDIA_MAX_WIDTH, MEDIA_MAX_WIDTH)), recorder.requests)
    }

    private fun rich(
        photo: Photo,
        hasSpoiler: Boolean = false,
    ): MessageContent {
        val block = RichBlock.Photo(0, photo, RichCaption.Empty, url = "", hasSpoiler = hasSpoiler)
        return MessageContent.RichMessage(RichMessage(persistentListOf(block), isRtl = false, isFull = true))
    }

    private companion object {
        const val PHONE_360 = "w360dp-h800dp-xxhdpi"
        const val PHONE_411 = "w411dp-h900dp-xxhdpi"
        const val TABLET_840 = "w840dp-h1200dp-xxhdpi"
        const val FILE_1280 = 103
        const val FILE_2560 = 104

        val SQUARE_PHOTO = photo(1, 1)
        val WIDE_PHOTO = photo(16, 9)
        val TALL_PHOTO = photo(9, 16)

        /** A photo of the shape [across] by [down] in four sizes, with file ids 101 (smallest) to 104. */
        fun photo(
            across: Int,
            down: Int,
        ): Photo {
            val sizes =
                listOf(320, 800, 1280, 2560).mapIndexed { index, width ->
                    PhotoSize("$width", width, width * down / across, FileRef(101 + index, 0))
                }
            return Photo(sizes.toImmutableList(), minithumbnail = null)
        }
    }
}
