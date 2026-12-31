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
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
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

    @Test
    fun `an album that changes its height keeps its upper edge with the messages above it`() {
        forEachAlbum { name, photos, settled, album ->
            setScreen(chat())
            val before = framesOf(album(1), if (settled) ALL_FRAMES else PART_WAY)
            val frames = framesOf(album(photos))

            val top = frames.first().getValue(ALBUM).top
            assertEquals("$name: its upper edge jumps", before.last().getValue(ALBUM).top, top, before.lastStep())
            assertMoveTogether(name, frames)
            val heights = frames.map { it.getValue(ALBUM).height }.distinct()
            assertTrue("$name: $heights", heights.single() != before.last().getValue(ALBUM).height)
        }
    }

    @Test
    fun `an album that changes again while it moves goes on from there`() {
        forEachAlbum { name, photos, settled, album ->
            setScreen(chat())
            var before = framesOf(album(1), if (settled) ALL_FRAMES else PART_WAY)
            for (count in 2..photos) {
                val frames = framesOf(album(count), if (count == photos) ALL_FRAMES else PART_WAY)
                val top = frames.first().getValue(ALBUM).top
                assertEquals("$name: it jumps at $count", before.last().getValue(ALBUM).top, top, before.lastStep())
                assertMoveTogether("$name, $count photos", frames)
                before = frames
            }
        }
    }

    @Test
    fun `an album and a new message below it move together`() {
        val new = message(ALBUM + 1, outgoing = false)
        forEachAlbum { name, photos, settled, album ->
            setScreen(chat())
            // Those that come into view at the top as well are brought there by the list itself.
            val seen = framesOf(album(1), if (settled) ALL_FRAMES else PART_WAY).last().keys + new.id
            assertMoveTogether("$name, in one update", framesOf(listOf(new) + album(photos)), seen)

            setScreen(chat())
            framesOf(album(1), if (settled) ALL_FRAMES else PART_WAY)
            framesOf(album(photos), PART_WAY)
            assertMoveTogether("$name, on its way", framesOf(listOf(new) + album(photos)))
        }
    }

    @Test
    fun `an album is at its new place at once where new messages do not rise`() {
        val text = FormattedText("$MESSAGE${LAST - 2}." + " Longer.".repeat(30), persistentListOf())
        val translated = persistentMapOf(LAST - 2 to BubbleTranslation.Shown(text, "es"))
        forEachAlbum { name, photos, _, album ->
            for (scrolled in listOf(1f, 300f)) {
                setScreen(album(1))
                composeRule.runOnIdle { listState.dispatchRawDelta(scrolled) }
                assertStill(framesOf(album(photos)), setOf(ALBUM))
            }

            setScreen(album(1))
            framesOf(stateOf(album(1)).withTranslations(translated), PART_WAY)
            val changing = framesOf(stateOf(album(photos)).withTranslations(translated))
            assertStill(changing, setOf(ALBUM))
            assertTrue("$name: they do not follow the bubble", changing.all { (it.gaps().first() - GAP) in -1f..1f })

            setScreen(album(1))
            lift.showsMenu = true
            assertStill(framesOf(album(photos)), setOf(ALBUM))
            lift.showsMenu = false

            setAnimatorScale(0f)
            setScreen(album(1))
            assertStill(framesOf(album(photos)))
            setAnimatorScale(1f)
        }
    }

    /**
     * Runs [check] for sent and received albums that get taller (4 photos) and lower (2), once they rest and while they
     * still rise: with the list's entries for each count of photos.
     */
    private fun forEachAlbum(
        check: (name: String, photos: Int, settled: Boolean, album: (Int) -> List<ChatItem>) -> Unit,
    ) {
        for (outgoing in listOf(true, false)) {
            val entries = { count: Int -> listOf(album(count, outgoing)) + chat() }
            for (photos in listOf(4, 2)) {
                val name = "${if (outgoing) "sent" else "received"}, $photos photos"
                check("$name, settled", photos, true, entries)
                check("$name, rising", photos, false, entries)
            }
        }
    }

    /** Each two entries on screen, or of those [among] them, are as far apart in all [frames], within 1 px. */
    private fun assertMoveTogether(
        name: String,
        frames: List<Map<Long, Row>>,
        among: Set<Long>? = null,
    ) = frames.forEachIndexed { index, frame ->
        val gaps = frame.filterKeys { among == null || it in among }.gaps()
        assertTrue("$name, frame $index: $gaps", gaps.all { abs(it - GAP) <= 1f })
    }

    /** The gaps between the entries, from the newest up. */
    private fun Map<Long, Row>.gaps(): List<Float> =
        entries.sortedByDescending { it.key }.zipWithNext { (_, below), (_, above) -> below.top - above.bottom }

    /** How far the album moved in the last frame, and 1 px more: at most as far does it go in the next one. */
    private fun List<Map<Long, Row>>.lastStep(): Float =
        takeLast(2).let { (before, last) -> abs(last.getValue(ALBUM).top - before.getValue(ALBUM).top) } + 1f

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

    /** An album of [count] photos, the first of them tall: with the second one it is lower, with four taller. */
    private fun album(
        count: Int,
        outgoing: Boolean,
    ): ChatItem.Bubble {
        val photos = ContentPreviewData.album(count, minithumbnail = null)
        val ids = List(count) { ALBUM + it }.toImmutableList()
        val message = message(ALBUM, outgoing)
        return message.copy(content = photos.first(), album = MessageAlbum(1, ids, photos), itemKey = ALBUM)
    }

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
        const val ALBUM = LAST + 1

        /** Between two messages that are no group, in pixels. */
        const val GAP = 24
        val LINK = LinkPreviewCard("https://example.org", "Example", "A page", "What it is about")

        /** Longer than the springs take to settle. */
        const val ALL_FRAMES = 60
        const val PART_WAY = 9
    }
}
