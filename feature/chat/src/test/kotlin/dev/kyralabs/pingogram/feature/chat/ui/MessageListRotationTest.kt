package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The message list at another width, as when the phone is rotated ([keepPlaceAtNewWidth]): the same part of a post
 * taller than the screen stays at the bottom, there and back. Also measured ahead ([looksAhead]), as in the app, whose
 * `SharedTransitionLayout` is around every screen.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w900dp-h900dp")
class MessageListRotationTest(
    private val looksAhead: Boolean,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var listState: LazyListState
    private var window by mutableStateOf(PORTRAIT)

    @Test
    fun `the same part of a tall post stays at the bottom, there and back, in every frame`() {
        setScreen(chat())
        // Further than the post is high on the side: the list would go on to other posts.
        scrollUp { size -> size * 3 / 4 }
        val before = bottom()
        val offset = entry(TALL_POST).offset

        val turned = framesOfRotation(LANDSCAPE)
        val height = entry(TALL_POST).size
        assertTrue("Lower than it was scrolled: $height, $offset", height < -offset)
        assertSamePart(before, bottom())

        val turnedBack = framesOfRotation(PORTRAIT)
        assertEquals(offset.toFloat(), entry(TALL_POST).offset.toFloat(), ROUNDING)

        (turned + turnedBack).forEach { assertSamePart(before, it) }
    }

    @Test
    fun `rotated many times, the place does not wander`() {
        setScreen(chat())
        scrollUp { size -> size / 2 }
        val offset = entry(TALL_POST).offset

        repeat(TURNS) {
            rotate(LANDSCAPE)
            rotate(PORTRAIT)
        }

        assertEquals(offset.toFloat(), entry(TALL_POST).offset.toFloat(), ROUNDING)
    }

    @Test
    fun `at the newest message the list stays there`() {
        setScreen(chat())

        rotate(LANDSCAPE)

        assertFalse(listState.canScrollBackward)
        assertEquals(TALL_POST, bottom().first)
    }

    @Test
    fun `an anchor that comes with the rotation wins`() {
        var state by mutableStateOf(chat())
        setScreen { state }
        scrollUp { size -> size / 2 }

        window = LANDSCAPE
        state = state.withAnchor(ListAnchor(id = 1, AnchorTarget.Message(FAR_BACK)))
        composeRule.waitForIdle()

        val layout = listState.layoutInfo
        assertEquals((layout.viewport - entry(FAR_BACK).size) / 2, entry(FAR_BACK).offset)
    }

    @Test
    fun `at the chat's start the place stays too`() {
        setScreen(chat(short = 1))
        scrollUp { size -> size * 2 }
        assertFalse(listState.canScrollForward)
        val before = bottom()

        rotate(LANDSCAPE)
        assertSamePart(before, bottom())

        rotate(PORTRAIT)
        assertSamePart(before, bottom())
    }

    private fun assertSamePart(
        expected: Pair<Any, Float>,
        actual: Pair<Any, Float>,
    ) {
        assertEquals(expected.first, actual.first)
        assertEquals(expected.second, actual.second, 0.01f)
    }

    /** The newest entry on screen, and the part of it below the bottom. */
    private fun bottom(): Pair<Any, Float> =
        listState.layoutInfo.visibleItemsInfo
            .first { it.offset + it.size > 0 }
            .let { it.key to -it.offset / it.size.toFloat() }

    private fun entry(key: Any) = listState.layoutInfo.visibleItemsInfo.single { it.key == key }

    private fun scrollUp(by: (size: Int) -> Int) {
        composeRule.runOnIdle { listState.dispatchRawDelta(by(entry(TALL_POST).size).toFloat()) }
        composeRule.waitForIdle()
    }

    private fun rotate(to: DpSize) {
        window = to
        composeRule.waitForIdle()
    }

    /** What [bottom] is in each frame while the phone rotates, from the first at the new width on. */
    private fun framesOfRotation(to: DpSize): List<Pair<Any, Float>> {
        val widthBefore = listState.layoutInfo.viewportSize.width
        composeRule.mainClock.autoAdvance = false
        window = to
        val frames =
            List(FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.runOnIdle { listState.layoutInfo.viewportSize.width to bottom() }
            }.dropWhile { (width) -> width == widthBefore }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertTrue("Frames at the new width: ${frames.size}", frames.size > FRAMES / 2)
        return frames.map { (_, bottom) -> bottom }
    }

    private fun setScreen(state: ChatUiState) = setScreen { state }

    private fun setScreen(state: () -> ChatUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                if (looksAhead) LookaheadScope { Screen(state()) } else Screen(state())
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Screen(state: ChatUiState) {
        val listState = rememberLazyListState().also { listState = it }
        Box(Modifier.size(window)) {
            ChatScreen(state = state, onEvent = {}, onBack = {}, listState = listState)
        }
    }

    /** A tall post, [TALL_POST], after [short] short ones, newest first as the list takes them. */
    private fun chat(short: Int = SHORT_POSTS): ChatUiState {
        val today = UiText.resource(R.string.chat_date_today)
        val tall = post(TALL_POST, (1..WORDS).joinToString(" ") { "word$it" })
        val items =
            listOf(tall) + (TALL_POST - 1 downTo TALL_POST - short).map { post(it, "Post $it") } +
                ChatItem.DateSeparator(epochDay = 1, date = today)
        return ChatUiState(
            header = ChatPreviewData.privateChat.header,
            content = ChatContent.Content(items.toImmutableList(), reachedStart = true, isLoadingOlder = false, null),
        )
    }

    private fun ChatUiState.withAnchor(anchor: ListAnchor) =
        copy(content = (content as ChatContent.Content).copy(anchor = anchor))

    private fun post(
        id: Long,
        text: String,
    ): ChatItem.Bubble {
        val formatted = FormattedText(text, persistentListOf())
        return ChatItem.Bubble(
            id = id,
            isOutgoing = false,
            position = GroupPosition.Single,
            sender = UiText.Plain("Ada"),
            senderId = 2,
            showsSenderName = false,
            avatar = null,
            hasAvatarColumn = false,
            time = "9:41 AM",
            isEdited = false,
            status = null,
            forwardedFrom = null,
            reply = null,
            content = MessageContent.Text(formatted, linkPreview = null),
            contentLabel = null,
            text = formatted,
            spoilersRevealed = false,
            linkPreview = null,
            reactions = persistentListOf(),
            date = UiText.resource(R.string.chat_date_today),
        )
    }

    companion object {
        private const val TALL_POST = 80L
        private const val SHORT_POSTS = 60
        private const val FAR_BACK = 40L
        private const val WORDS = 1_200
        private const val TURNS = 10
        private const val FRAMES = 10

        /** What rounding to pixels at the lower height leaves of the place, in pixels. */
        private const val ROUNDING = 4f
        private val PORTRAIT = DpSize(411.dp, 860.dp)
        private val LANDSCAPE = DpSize(860.dp, 411.dp)

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "measured ahead: {0}")
        fun parameters() = listOf(false, true)
    }
}
