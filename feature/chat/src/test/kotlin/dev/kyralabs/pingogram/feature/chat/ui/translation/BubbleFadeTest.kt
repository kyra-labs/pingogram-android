package dev.kyralabs.pingogram.feature.chat.ui.translation

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.GroupPosition
import dev.kyralabs.pingogram.feature.chat.ui.MessageAlbum
import dev.kyralabs.pingogram.feature.chat.ui.MessageBubbleRow
import dev.kyralabs.pingogram.feature.chat.ui.MessageShortcuts
import dev.kyralabs.pingogram.feature.chat.ui.OutgoingStatus
import dev.kyralabs.pingogram.feature.chat.ui.albumKey
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.rememberBubbleResources
import dev.kyralabs.pingogram.feature.chat.ui.rememberMessageJumpState
import dev.kyralabs.pingogram.feature.chat.ui.voice.ValueAnimatorDirect
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.reflector.Reflector.reflector
import kotlin.math.abs

/**
 * What fades in one bubble as its text changes to a translation and back (`docs/DESIGN_SYSTEM.md` §6 "Message
 * translation"): the texts, each laid out once, the label of its meta, and the meta itself where it comes with it. And
 * its time alone, as a new message joins its group (§5.1, Q-13).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubbleFadeTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val listState = LazyListState()
    private var held = false
    private val changes = BubbleChanges(listState, held = { held })
    private var bubble by mutableStateOf(bubble())

    @After
    fun moveAgain() = setAnimatorScale(1f)

    @Test
    fun `the texts fade over one another, and only the new one is left`() {
        setBubble()

        show(translated())
        val motion = motion()
        assertEquals(listOf(1f, 0f), motion.textAlphas())
        val frames = framesUntilRest { motion.textAlphas() }

        val midway = frames.filter { (old, new) -> old in PART && new in PART }
        assertTrue("no frame shows both texts part of the way: $frames", midway.isNotEmpty())
        assertTrue("the old text came back: $frames", frames.zipWithNext { a, b -> b[0] <= a[0] }.all { it })
        assertEquals(listOf(0f, 1f), frames.last())
        assertTrue("the change is still under way", changes.bubbles.isEmpty())
    }

    @Test
    fun `each text is laid out once`() {
        setBubble()
        show(translated())
        val texts = motion().texts.map { it.value }
        val laidOut = texts.map { assertNotNullOf(it.layout.result) }

        framesUntilRest { texts.forEachIndexed { index, text -> assertSame(laidOut[index], text.layout.result) } }
    }

    @Test
    fun `the label turns into the next one in its place`() {
        bubble = bubble(BubbleTranslation.Translating)
        setBubble()

        show(translated())
        val motion = motion()
        val label = { motion.labels.map { it.value to it.alpha.value } }
        assertEquals(listOf(BubbleTranslation.Translating to 1f, bubble.translation to 0f), label())
        val offset = motion.labelOffset
        val offsets = framesUntilRest { motion.labelOffset }

        assertTrue("the new label does not start where the old one did", offset > 0)
        assertTrue("the label did not slide: $offsets", offsets.any { it in 1 until offset })
        assertEquals(
            1f to 0,
            motion.labels
                .last()
                .alpha.value to offsets.last(),
        )
        assertEquals("the time fades with the label", 1f, motion.meta.value)
    }

    @Test
    fun `a meta that comes only with the label fades in and out as a whole`() {
        bubble = bubble(showsTime = false)
        setBubble()

        show(translated())
        val arriving = motion()
        assertEquals(
            0f to 1f,
            arriving.meta.value to
                arriving.labels
                    .last()
                    .alpha.value,
        )
        val coming = framesUntilRest { arriving.meta.value }
        show(bubble(showsTime = false))
        val leaving = motion()
        val going = framesUntilRest { leaving.meta.value }

        assertTrue("$coming", coming.any { it in PART } && coming.last() == 1f)
        assertTrue("$going", going.any { it in PART } && going.last() == 0f)
    }

    @Test
    fun `a label has the room of the one before it, then its own`() {
        bubble = bubble(BubbleTranslation.Translating)
        setBubble()
        val before = widthOf("Translating…")

        show(translated())
        val motion = motion()
        val rooms = listOf(motion.labelRoom) + framesUntilRest { motion.labelRoom }

        assertEquals("the label before it is cut", before, rooms.first())
        assertTrue("it does not open little by little: $rooms", rooms.any { it in before + 1 until rooms.last() })
        assertEquals("it is not whole at the end", widthOf("Translated from Spanish"), rooms.last())
    }

    @Test
    fun `the text keeps clear of the label as wide as it is now, not as it will be`() {
        bubble = bubble(BubbleTranslation.Translating)
        setBubble()

        show(translated())
        val motion = motion()
        val starts = listOf(motion.metaStart()) + framesUntilRest { motion.metaStart() }

        assertTrue("the message's own text is cut: $starts", starts.first() > widthOf("Hola"))
    }

    private fun BubbleMotion.metaStart() = checkNotNull(window).run { metaStart - start }

    @Test
    fun `a meta that comes with its label stays in its place, also when the change turns back`() {
        bubble = bubble(showsTime = false)
        setBubble()

        show(bubble(BubbleTranslation.Translating))
        val coming = listOf(timePlace()) + framesOf(PART_WAY) { timePlace() }
        show(translated())
        val sliding = listOf(coming.last(), timePlace()) + framesOf(PART_WAY) { timePlace() }
        show(bubble(showsTime = false))
        val going = listOf(sliding.last(), timePlace()) + framesOf(PART_WAY) { timePlace() }

        assertEquals("it moves as it comes: $coming", 1, coming.distinct().size)
        val step = sliding.zipWithNext { a, b -> (b - a).getDistance() }.max()
        val turn = going.zipWithNext { a, b -> (b - a).getDistance() }.max()
        assertTrue("it jumped by $turn as it turned back, by $step before: $going", step > 0f && turn <= step)
    }

    @Test
    fun `changing back on the way turns the texts back from their alphas`() {
        setBubble()
        val original = bubble
        show(translated())
        val motion = motion()
        repeat(PART_WAY) { composeRule.mainClock.advanceTimeByFrame() }
        val (old, new) = motion.textAlphas()
        composeRule.mainClock.advanceTimeByFrame()
        val (older, newer) = motion.textAlphas()

        show(original)

        val shown = changes.bubbles.single()
        assertSame("another change took over", motion, shown.motion)
        // They trade places, each no further on than one more frame of the way it was on takes it.
        val (leaving, coming) = motion.textAlphas()
        assertEquals("the new text jumped", newer, leaving, newer - new)
        assertEquals("the old text jumped", older, coming, old - older)
        assertEquals(listOf(0f, 1f), framesUntilRest { motion.textAlphas() }.last())
        assertEquals(
            original.text,
            shown.texts
                .single()
                .bubble.text,
        )
    }

    @Test
    fun `a change that turned back ends as the bubble looks at rest`() {
        // Longer than its translation, so it is where the label was.
        val original = bubble(showsTime = false, message = TRANSLATION)
        bubble = original
        setBubble()
        val short = BubbleTranslation.Shown(FormattedText("Hi", persistentListOf()), "es")
        for (next in listOf(BubbleTranslation.Translating, short)) {
            show(bubble(next, message = TRANSLATION))
            framesOf(PART_WAY) { }
        }
        show(original)

        val last = framesUntilRest { picture() }.last()
        val rest = framesOf(PART_WAY) { picture() }.last()

        assertTrue("it jumps as the change ends", last.sameAs(rest))
    }

    private fun picture(): Bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()

    @Test
    fun `a bubble that shows translated, or changes in another way, moves nothing`() {
        bubble = translated()
        setBubble()
        show(translated().copy(isEdited = true))
        assertTrue(changes.bubbles.isEmpty())
        show(translated().copy(text = FormattedText("An edited text", persistentListOf())))

        assertTrue(changes.bubbles.isEmpty())
    }

    @Test
    fun `as a message joins its group it gets narrower while its time fades out, at its new height at once`() {
        setBubble()
        val before = picture()
        val size = bubbleSize()

        show(bubble.joined())
        val first = picture()
        val moving = listOf(bubbleSize()) + framesUntil(gone = TIME) { bubbleSize() }
        val last = picture()
        val rest = framesOf(PART_WAY) { picture() }.last()

        val widths = moving.map { it.width }
        val step = widths.zipWithNext { a, b -> abs(a - b) }.max()
        assertTrue("it jumps as it starts", first.sameAs(before))
        assertEquals("its height moves", setOf(size.height), moving.map { it.height }.toSet())
        assertEquals("it does not start at its old width", size.width, widths.first())
        assertTrue("it jumps by $step: $widths", step < (size.width - widths.last()) / 2)
        assertTrue("it jumps as the change ends", last.sameAs(rest))
    }

    @Test
    fun `where no new message rises its time goes at once`() {
        setBubble()
        val single = bubble
        val asToday =
            mapOf(
                "a tap on it" to { show(single.copy(showsTime = false)) },
                "under a message's menu" to {
                    held = true
                    show(single.joined())
                    held = false
                },
                "with reduced motion" to {
                    setAnimatorScale(0f)
                    show(single.joined())
                },
            )
        asToday.forEach { (name, change) ->
            show(single)
            change()

            assertFalse(name, isShown(TIME))
        }
    }

    @Test
    fun `a translation that comes as its time fades out takes over from where it is`() {
        setBubble()
        show(bubble.joined())
        val widths = listOf(bubbleSize().width) + framesOf(PART_WAY) { bubbleSize().width }

        show(translated().joined())

        assertTrue("the entries around it do not follow", changes.areRunning)
        assertEquals("it jumped", widths.last(), bubbleSize().width)
    }

    @Test
    fun `it goes on from where it is as its message gets another id`() {
        setBubble()
        val message = bubble.copy(itemKey = 7L, isOutgoing = true, status = OutgoingStatus.Pending)
        val album = message.copy(itemKey = albumKey(ALBUM)).withPhotos(1)
        val cases =
            mapOf(
                "sent, as its time fades out" to listOf(message, message.joined(), message.joined()),
                "sent, on its way to its translation" to listOf(message, message.inEnglish(), message.inEnglish()),
                "an album with more photos" to listOf(album, album.inEnglish(), album.inEnglish().withPhotos(4)),
            )
        cases.forEach { (name, steps) ->
            val (before, changing, later) = steps

            fun sizes(id: Long): List<IntSize> {
                show(before)
                composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
                show(changing)
                val sizes = framesOf(PART_WAY) { bubbleSize() }
                show(later.copy(id = id))
                return sizes + bubbleSize() + framesOf(MAX_FRAMES / 4) { bubbleSize() }
            }
            val sizes = sizes(id = 1)

            assertTrue("$name: it does not move: $sizes", sizes.distinct().size > PART_WAY)
            assertEquals(name, sizes, sizes(id = 2))
        }
    }

    private fun ChatItem.Bubble.inEnglish() = translated().let { copy(translation = it.translation, text = it.text) }

    /** This bubble's text as the caption of the first [count] photos of an album. */
    private fun ChatItem.Bubble.withPhotos(count: Int): ChatItem.Bubble {
        val photos = ContentPreviewData.album(count, minithumbnail = null)
        val ids = List(count) { id + it }.toImmutableList()
        return copy(content = photos.first(), album = MessageAlbum(ALBUM, ids, photos))
    }

    /** This bubble, first of the group that a message below it starts with it. */
    private fun ChatItem.Bubble.joined() = copy(position = GroupPosition.First, showsTime = translation != null)

    /** The size of the bubble around the text. */
    private fun bubbleSize(): IntSize {
        val text = node(if (isShown("Hola")) "Hola" else TRANSLATION)
        return checkNotNull(text.layoutInfo.coordinates.parentLayoutCoordinates).size
    }

    private fun isShown(text: String) =
        composeRule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun <T> framesUntil(
        gone: String,
        look: () -> T,
    ): List<T> {
        val seen = mutableListOf<T>()
        while (isShown(gone) && seen.size < MAX_FRAMES) {
            assertFalse("the entries around it do not glide", changes.areRunning)
            seen += framesOf(1, look)
        }
        return seen
    }

    private fun setAnimatorScale(scale: Float) = reflector(ValueAnimatorDirect::class.java).setDurationScale(scale)

    private fun setBubble() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val resources = rememberBubbleResources(rememberMessageJumpState(), remember { MessageShortcuts() })
                CompositionLocalProvider(LocalBubbleChanges provides changes) {
                    LazyColumn(Modifier.fillMaxSize(), listState, reverseLayout = true) {
                        item(key = bubble.key) { MessageBubbleRow(bubble, null, Playback.Stopped, resources, {}) }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun show(next: ChatItem.Bubble) {
        bubble = next
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun motion(): BubbleMotion = assertNotNullOf(changes.bubbles.single().motion)

    /** Where the time is in the bubble: its place in the meta, and the meta's in the bubble. */
    private fun timePlace(): Offset {
        val time = node("9:41 AM").layoutInfo.coordinates
        return time.positionInParent() + checkNotNull(time.parentLayoutCoordinates).positionInParent()
    }

    private fun widthOf(text: String): Int = node(text).size.width

    private fun node(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()

    private fun <T> framesOf(
        frames: Int,
        look: () -> T,
    ): List<T> =
        List(frames) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            look()
        }

    private fun BubbleMotion.textAlphas() = texts.map { it.alpha.value }

    private fun <T> framesUntilRest(look: () -> T): List<T> {
        val seen = mutableListOf<T>()
        while (changes.bubbles.isNotEmpty() && seen.size < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            seen += look()
        }
        return seen
    }

    private fun <T : Any> assertNotNullOf(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    private fun translated() = bubble(BubbleTranslation.Shown(FormattedText(TRANSLATION, persistentListOf()), "es"))

    private fun bubble(
        translation: BubbleTranslation? = null,
        showsTime: Boolean = true,
        message: String = "Hola",
    ): ChatItem.Bubble {
        val text = FormattedText(message, persistentListOf())
        return ChatItem.Bubble(
            id = 1,
            isOutgoing = false,
            position = GroupPosition.Single,
            sender = UiText.Plain("Ada"),
            senderId = 2,
            showsSenderName = false,
            avatar = null,
            hasAvatarColumn = false,
            time = TIME,
            isEdited = false,
            status = null,
            forwardedFrom = null,
            reply = null,
            content = MessageContent.Text(text, linkPreview = null),
            contentLabel = null,
            text = translation?.shownText ?: text,
            spoilersRevealed = false,
            linkPreview = null,
            reactions = persistentListOf(),
            date = UiText.Plain("Today"),
            translation = translation,
            showsTime = showsTime || translation != null,
        )
    }

    private companion object {
        const val TIME = "9:41 AM"
        const val TRANSLATION = "Hello, and a few more words, so that it takes more than one line of the bubble"

        /** Neither gone nor there. */
        val PART = 0.02f..0.98f
        const val PART_WAY = 5
        const val MAX_FRAMES = 200
        const val SETTLE_MILLIS = 2_000L
        const val ALBUM = 9L
    }
}
