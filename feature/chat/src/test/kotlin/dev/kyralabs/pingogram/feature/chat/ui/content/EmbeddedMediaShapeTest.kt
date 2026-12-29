package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.PollMedia
import dev.kyralabs.pingogram.core.domain.model.RichBlock
import dev.kyralabs.pingogram.core.domain.model.RichCaption
import dev.kyralabs.pingogram.core.domain.model.RichMessage
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** Media of a poll or a rich message, narrower than `mediaMaxWidth` inside a phone's bubble, keeps its shape. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = SHAPE_WINDOW)
internal class EmbeddedMediaShapeTest(
    private val inPoll: Boolean,
    private val kind: ShapeKind,
    private val shape: MediaShape,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `embedded media is as tall as its shape at its laid-out width`() {
        val content = if (inPoll) poll() else rich()
        composeRule.showRow(shapeBubble(content), CONVERSATION.dp)

        val label = if (inPoll) R.string.poll_open_photo else R.string.content_open
        val actual = composeRule.mediaSizes(label).single()

        // The bubble pads its content by 12 dp a side.
        assertEquals(bubbleMediaWidth(CONVERSATION) - 2 * 12.asPx(), actual.width)
        assertShape(shapeAt(actual.width, shape.width, shape.height), actual)
    }

    private fun poll(): MessageContent {
        val media =
            when (val content = kind.content(shape)) {
                is MessageContent.Photo -> PollMedia.Photo(content.photo)
                is MessageContent.Video -> PollMedia.Video(content.video)
                else -> error("A poll has no $kind")
            }
        return ContentPreviewData.poll(voted = false).copy(media = media)
    }

    private fun rich(): MessageContent {
        val caption = RichCaption.Empty
        val block =
            when (val content = kind.content(shape)) {
                is MessageContent.Photo -> RichBlock.Photo(0, content.photo, caption, url = "", hasSpoiler = false)
                is MessageContent.Video -> RichBlock.Video(0, content.video, caption, hasSpoiler = false)
                is MessageContent.Animation -> RichBlock.Animation(0, content.animation, caption, hasSpoiler = false)
                else -> error("A rich message has no $kind")
            }
        return MessageContent.RichMessage(RichMessage(persistentListOf(block), isRtl = false, isFull = true))
    }

    companion object {
        private const val CONVERSATION = 360

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "poll {0}, {1}, {2}")
        fun cases(): List<Array<Any>> =
            listOf(true, false).flatMap { inPoll ->
                ShapeKind.entries
                    .filterNot { inPoll && it == ShapeKind.Gif }
                    .flatMap { kind -> listOf(SQUARE, WIDESCREEN).map { arrayOf(inPoll, kind, it) } }
            }
    }
}
