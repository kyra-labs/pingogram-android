package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SponsoredPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.translation.BubbleTranslation
import dev.kyralabs.pingogram.feature.chat.ui.translation.withTranslations
import dev.kyralabs.pingogram.feature.chat.ui.voice.ValueAnimatorDirect
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.reflector.Reflector.reflector
import kotlin.math.abs

/**
 * New messages at the chat's end rise into the list together with the messages above them (`docs/DESIGN_SYSTEM.md`
 * §5.1, Q-13), looked at frame by frame with the clock stopped: the gaps between them never change, and nothing rises
 * where the list does not follow the newest message.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class RisingMessagesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var listState: LazyListState
    private lateinit var lift: MessageLiftState
    private var state by mutableStateOf(ChatUiState())

    @After
    fun moveAgain() = setAnimatorScale(1f)

    @Test
    fun `new messages rise with those above them`() {
        val received = message(LAST + 1, outgoing = false)
        val tall = message(LAST + 1, outgoing = false, text = "$MESSAGE${LAST + 1}." + "\nOne more line.".repeat(80))
        val cases =
            mapOf(
                "sent" to sent(),
                "received" to listOf(received) + chat(),
                "two at once" to listOf(message(LAST + 2, outgoing = true), received) + chat(),
                "with its day" to listOf(received, ChatItem.DateSeparator(2, ChatPreviewData.today)) + chat(),
                "taller than the screen" to listOf(tall) + chat(),
            )
        cases.forEach { (name, items) ->
            setScreen(chat())

            assertRiseTogether(name, framesOf(items).takeWhile { LAST in it }, LAST)
        }
    }

    @Test
    fun `the messages above one that loses the line of its time move with it`() {
        // Below a link's preview the time has a line of its own.
        fun List<ChatItem>.withLink() =
            map { if (it is ChatItem.Bubble && it.id == LAST) it.copy(linkPreview = LINK) else it }
        setScreen(chat().withLink())
        val height = rows().getValue(LAST).height

        val frames = framesOf(sent().withLink())

        val heights = frames.map { it.getValue(LAST).height }.distinct()
        assertTrue("its time had no line of its own, or its height moves: $heights", heights.single() < height)
        assertRiseTogether("a line shorter", frames, LAST - 1)
    }

    @Test
    fun `messages that come while others rise, and after it, keep their distance too`() {
        setScreen(chat())
        framesOf(sent(), PART_WAY)

        val middle = message(LAST + 1, outgoing = true, GroupPosition.Middle)
        val second = listOf(message(LAST + 2, outgoing = true, GroupPosition.Last), middle) + sent().drop(1)
        assertRiseTogether("second", framesOf(second, PART_WAY), LAST - 1)
        val third = listOf(message(LAST + 3, outgoing = false)) + second
        assertRiseTogether("third", framesOf(third), LAST - 1)
        assertRiseTogether("later", framesOf(listOf(message(LAST + 4, outgoing = true)) + third), LAST - 1)
    }

    @Test
    fun `a message does not rise again once it is sent, or as it moves below another one`() {
        setScreen(chat())
        framesOf(sent())
        assertStill(framesOf(sent(OutgoingStatus.Sent)))

        val received = message(LAST + 1, outgoing = false)
        val own = message(LAST + 2, outgoing = true)
        setScreen(listOf(received, own) + chat())
        val before = rows().getValue(own.id).top

        assertEquals(before, framesOf(listOf(own, received) + chat()).first().getValue(own.id).top, 1f)
    }

    @Test
    fun `above a sponsored message a new one fades in at its place`() {
        val ad = ChatItem.Sponsored(SponsoredPreviewData.text, ChatPreviewData.today)
        setScreen(listOf(ad) + chat())

        assertStill(framesOf(listOf(ad, message(LAST + 1, outgoing = false)) + chat()), setOf(LAST + 1))
    }

    @Test
    fun `older and newer pages do not rise`() {
        setScreen(chat().drop(PAGE), reachedEnd = false)
        val before = rows().keys - (LAST - PAGE)

        assertStill(framesOf(chat(), reachedEnd = true), before)
        assertStill(framesOf(chat() + message(0, outgoing = false)))
    }

    @Test
    fun `nothing rises in a list that is scrolled up or under a message's menu`() {
        for (scrolled in listOf(1f, 1000f)) {
            setScreen(chat())
            composeRule.runOnIdle { listState.dispatchRawDelta(scrolled) }

            val frames = framesOf(sent())

            assertStill(frames, frames.first().keys.filter { it > LAST })
        }
        setScreen(chat())
        lift.showsMenu = true

        assertStill(framesOf(sent()))
    }

    @Test
    fun `with reduced motion everything is at its place at once`() {
        setAnimatorScale(0f)
        setScreen(chat())

        assertStill(framesOf(sent()))
    }

    @Test
    fun `while a message changes to its translation new ones do not rise`() {
        val text = FormattedText("$MESSAGE${LAST - 2}." + " Longer.".repeat(30), persistentListOf())
        val translated = persistentMapOf(LAST - 2 to BubbleTranslation.Shown(text, "es"))
        setScreen(chat())
        framesOf(stateOf(chat()).withTranslations(translated), PART_WAY)

        assertStill(framesOf(stateOf(sent()).withTranslations(translated)), setOf(LAST + 1))
    }

    /** From message [first] down all move as one: the gap between each two is the same in all [frames], within 1 px. */
    private fun assertRiseTogether(
        name: String,
        frames: List<Map<Long, Row>>,
        first: Long,
    ) {
        val messages = first..frames.first().keys.max()
        messages.zipWithNext { above, below ->
            val gaps = frames.map { it.getValue(below).top - it.getValue(above).bottom }
            assertTrue("$name, between $above and $below: $gaps", gaps.all { abs(it - gaps.last()) <= 1f && it > 0 })
        }
        val tops = frames.map { it.getValue(messages.last).top }
        assertTrue("$name, not from below: $tops", tops.first() - tops.last() > 1f)
        assertTrue("$name, not on its way: $tops", tops.count { it < tops.first() && it > tops.last() } > 1)
    }

    /** [messages] are at the same places in all [frames]. */
    private fun assertStill(
        frames: List<Map<Long, Row>>,
        messages: Collection<Long> = frames.last().keys,
    ) = messages.forEach { id ->
        val tops = frames.map { it.getValue(id).top }
        assertTrue("$id moved: $tops", tops.all { it == tops.first() })
    }

    private fun setScreen(
        items: List<ChatItem>,
        reachedEnd: Boolean = true,
    ) {
        composeRule.mainClock.autoAdvance = true
        state = stateOf(items, reachedEnd)
        if (!::listState.isInitialized) {
            composeRule.setContent {
                PingogramTheme(dynamicColor = false) {
                    listState = rememberLazyListState()
                    lift = rememberMessageLiftState()
                    ChatScreen(state = state, onEvent = {}, onBack = {}, listState = listState, lift = lift)
                }
            }
        }
        composeRule.runOnIdle { listState.requestScrollToItem(0) }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun framesOf(
        items: List<ChatItem>,
        frames: Int = ALL_FRAMES,
        reachedEnd: Boolean = true,
    ) = framesOf(stateOf(items, reachedEnd), frames)

    /** Where the messages on screen are drawn in each frame from the one that shows [next] on. */
    private fun framesOf(
        next: ChatUiState,
        frames: Int = ALL_FRAMES,
    ): List<Map<Long, Row>> {
        state = next
        Snapshot.sendApplyNotifications()
        return List(frames) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            rows()
        }
    }

    private fun rows(): Map<Long, Row> =
        listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }.associateWith { id ->
            val node = composeRule.onNode(hasContentDescription("$MESSAGE$id.", substring = true)).fetchSemanticsNode()
            // Through the layers, as it is drawn: the node's own position can be a frame behind when nothing draws.
            val row = node.layoutInfo.coordinates
            Row(row.findRootCoordinates().localBoundingBoxOf(row, clipBounds = false).top, row.size.height)
        }

    private fun stateOf(
        items: List<ChatItem>,
        reachedEnd: Boolean = true,
    ): ChatUiState {
        val content = ChatPreviewData.content(*items.toTypedArray()).copy(reachedEnd = reachedEnd)
        return ChatUiState(ChatPreviewData.privateChat.header, content, composer = ChatPreviewData.canWrite)
    }

    /** [LAST] messages, the newest first, the user's and the other's in turns. */
    private fun chat(): List<ChatItem> = (LAST downTo 1L).map { message(it, outgoing = it % 2 == 0L) }

    /** [chat] with a message sent after its last one, which is the user's too: the two are a group. */
    private fun sent(status: OutgoingStatus = OutgoingStatus.Pending): List<ChatItem> {
        val sent = message(LAST + 1, outgoing = true, GroupPosition.Last, status)
        return listOf(sent, message(LAST, outgoing = true, GroupPosition.First)) + chat().drop(1)
    }

    private fun message(
        id: Long,
        outgoing: Boolean,
        position: GroupPosition = GroupPosition.Single,
        status: OutgoingStatus = OutgoingStatus.Read,
        text: String = "$MESSAGE$id.",
    ) = ChatPreviewData.bubble(
        id = id,
        text = text,
        time = "9:41 AM",
        isOutgoing = outgoing,
        sender = UiText.Plain("Ada"),
        position = position,
        status = status.takeIf { outgoing },
    )

    private fun setAnimatorScale(scale: Float) = reflector(ValueAnimatorDirect::class.java).setDurationScale(scale)

    private class Row(
        val top: Float,
        val height: Int,
    ) {
        val bottom = top + height
    }

    private companion object {
        const val LAST = 40L
        const val MESSAGE = "Message "
        const val PAGE = 5
        val LINK = LinkPreviewCard("https://example.org", "Example", "A page", "What it is about")

        /** Longer than the springs take to settle. */
        const val ALL_FRAMES = 60
        const val PART_WAY = 9
    }
}
