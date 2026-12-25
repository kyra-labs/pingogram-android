package dev.kyralabs.pingogram.feature.chats.ui.snow

import android.app.ActivityManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import dev.kyralabs.pingogram.core.domain.model.FocusIcon
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.testing.FakeChatListSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakePowerSavingPolicy
import dev.kyralabs.pingogram.core.ui.theme.SNOWFALL_MILLIS
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chats.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.chats.ui.RecompositionCounter
import dev.kyralabs.pingogram.feature.chats.ui.focus.FocusPill
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import dev.kyralabs.pingogram.feature.chats.ui.setAnimatorDurationScale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * The holidays' snow in the Chats header (`REQUIREMENTS.md` FR-X31): when it starts, what keeps it away and what ends
 * it early, that it changes nothing of the header but what shows behind it, and what it costs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class HolidaySnowfallTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val scaffold = HolidaySnowScaffold()
    private val fall get() = scaffold.snow.fall

    @After
    fun animationsOn() = setAnimatorDurationScale(1f)

    @Test
    fun `it falls once for five seconds, counts as soon as it starts, and leaves nothing`() {
        show()
        assertEquals("before the list shows", 0, scaffold.starts)

        start()
        assertEquals(1, scaffold.starts)

        frames(SNOWFALL_MILLIS - MARGIN_MILLIS)
        assertNotNull("just before its end", fall)
        frames(2 * MARGIN_MILLIS)
        assertNull("after its end", fall)

        frames(SNOWFALL_MILLIS)
        assertNull(fall)
        assertEquals(1, scaffold.starts)
    }

    @Test
    fun `it falls again at the next opening`() {
        show()
        start()
        frames(SNOWFALL_MILLIS + MARGIN_MILLIS)

        change { scaffold.rules.value = HolidaySnowUiState(isAllowed = true) }

        assertNotNull(fall)
        assertEquals(2, scaffold.starts)
    }

    @Test
    fun `left as it falls, it falls again at the next opening, though nothing composed while the app was away`() {
        scaffold.focusPill = FocusPill("Work hours", FocusIcon.Work, endsAt = null)
        show()
        val without = pixels()
        start()
        frames(MIDDLE_MILLIS)

        scaffold.lifecycle.currentState = Lifecycle.State.CREATED
        withoutFrames()
        assertNull("away", fall)
        scaffold.lifecycle.currentState = Lifecycle.State.RESUMED
        scaffold.rules.value = HolidaySnowUiState(isAllowed = true)
        frames(START_MILLIS)

        assertNotNull("back", fall)
        assertEquals(2, scaffold.starts)
        assertShowsClearOfTexts(without)
    }

    @Test
    fun `a benchmark that holds it back has none, and nothing asks for its rules`() {
        lateinit var snow: HolidaySnow
        composeRule.setContent {
            CompositionLocalProvider(LocalHolidaySnowHeldBack provides true) {
                snow = rememberHolidaySnow(isListShown = true) { error("Asked for its rules") }
            }
        }
        composeRule.waitForIdle()

        assertFalse(snow.isDue)
    }

    @Test
    fun `it does not fall outside its season or with the decorations off, nor twice in an opening`() {
        scaffold.rules.value = HolidaySnowUiState(isAllowed = true, untilNextOpening = true)
        show()
        follow()
        assertStaysAway("already fallen")

        change { scaffold.rules.value = HolidaySnowUiState() }
        assertStaysAway("not allowed")
    }

    @Test
    fun `it waits while chats are selected`() =
        assertWaitsFor(
            { scaffold.state = ChatListPreviewData.selecting },
            { scaffold.state = ChatListPreviewData.contentWithFolders },
        )

    @Test
    fun `it waits while search is open`() =
        assertWaitsFor({ scaffold.searchOpen.value = true }, { scaffold.searchOpen.value = false })

    @Test
    fun `it waits while a screen covers the list`() =
        assertWaitsFor({ scaffold.isPaused = true }, { scaffold.isPaused = false })

    @Test
    fun `it waits until the tab is in front`() =
        assertWaitsFor(
            { scaffold.lifecycle.currentState = Lifecycle.State.STARTED },
            { scaffold.lifecycle.currentState = Lifecycle.State.RESUMED },
        )

    @Test
    fun `it waits for the header to be expanded`() {
        show()
        scroll(UP)

        follow()
        assertStaysAway("collapsed")

        scroll(DOWN)
        frames(SETTLE_MILLIS)
        assertNotNull("expanded", fall)
    }

    @Test
    fun `the archive has none`() {
        scaffold.state = ChatListPreviewData.archived
        show()
        follow()
        assertStaysAway("archive")
    }

    @Test
    fun `with reduced motion it does not fall`() {
        setAnimatorDurationScale(0f)
        show()
        follow()
        assertStaysAway("reduced motion")
    }

    @Test
    fun `on a phone low on memory it does not fall`() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(ActivityManager::class.java)
        shadowOf(manager).setIsLowRamDevice(true)
        show()
        follow()
        assertStaysAway("low RAM")
    }

    @Test
    fun `scrolling the header fades it out until the next opening`() = assertEnds { scroll(UP) }

    @Test
    fun `selecting a chat fades it out until the next opening`() =
        assertEnds {
            scaffold.state =
                ChatListPreviewData.selecting
        }

    @Test
    fun `opening search fades it out until the next opening`() = assertEnds { scaffold.searchOpen.value = true }

    @Test
    fun `leaving the tab fades it out until the next opening`() =
        assertEnds { scaffold.lifecycle.currentState = Lifecycle.State.STARTED }

    @Test
    fun `a chat opened over the list fades it out until the next opening`() = assertEnds { scaffold.isPaused = true }

    @Test
    fun `turning the decorations off fades it out until the next opening`() =
        assertEnds { scaffold.rules.value = HolidaySnowUiState(isAllowed = false, untilNextOpening = true) }

    @Test
    fun `with its real rules it starts after the list, and the switch ends it until the next opening`() {
        val settings = FakeChatListSettingsRepository()
        val app = AppInFront()
        val clock = FakeWallClock(Instant.parse("2026-12-25T09:00:00Z"))
        val rules =
            HolidaySnowViewModel(settings, FakePowerSavingPolicy(), HolidaySnowOpenings(app.lifecycle), clock)
        var isListShown by mutableStateOf(false)
        var made = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            if (isListShown) HolidaySnowRules(scaffold.snow) { rules.also { made++ } }
            scaffold.Content()
        }
        frames(SETTLE_MILLIS)

        composeRule.runOnUiThread { isListShown = true }
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("made with the list's first frame", 0, made)
        frames(SETTLE_MILLIS)
        assertNotNull("it falls", fall)

        change { settings.settings.value = ChatListSettings(showHolidayDecorations = false) }
        frames(SETTLE_MILLIS)
        assertNull("turned off", fall)

        change { settings.settings.value = ChatListSettings() }
        frames(SETTLE_MILLIS)
        assertNull("turned on again in the same opening", fall)

        change { clock.setTime(Instant.parse("2026-12-26T00:00:00Z")) }
        frames(SETTLE_MILLIS)
        assertNull("the next day, still open", fall)

        change {
            app.leave()
            app.open()
        }
        assertNotNull("at the next opening", fall)
    }

    @Test
    fun `leaving the app ends it at once`() {
        show()
        start()
        frames(MIDDLE_MILLIS)

        scaffold.lifecycle.currentState = Lifecycle.State.CREATED
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()

        assertNull(fall)
    }

    @Test
    fun `it moves nothing in the header, says nothing and takes no touches`() {
        show()
        val without = nodes()

        start()
        frames(MIDDLE_MILLIS)

        assertEquals(without, nodes())
        val search = RuntimeEnvironment.getApplication().getString(R.string.chat_list_search)
        composeRule.onNodeWithContentDescription(search).performClick()
        assertEquals(1, scaffold.searches)
    }

    @Test
    fun `it shows around the header's texts and never behind them or on the list`() {
        scaffold.focusPill = FocusPill("Work hours", FocusIcon.Work, endsAt = null)
        show()
        val without = pixels()

        start()
        assertShowsClearOfTexts(without)
    }

    @Test
    fun `as it falls nothing composes, and once it has ended no frame is drawn`() {
        show()
        start()
        val counter = RecompositionCounter().apply { start() }
        val recomposer = Recomposer.runningRecomposers.value.single()
        frames(MARGIN_MILLIS)
        val changes = recomposer.changeCount

        frames(SNOWFALL_MILLIS - 3 * MARGIN_MILLIS)
        assertNotNull(fall)
        assertEquals("recomposed while it falls", emptyList<String>(), counter.recomposed)
        assertEquals("compositions changed while it falls", changes, recomposer.changeCount)

        frames(3 * MARGIN_MILLIS)
        assertNull(fall)
        counter.reset()
        var draws = 0
        composeRule.activity.window.decorView.viewTreeObserver
            .addOnDrawListener { draws++ }
        repeat(IDLE_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            assertFalse("a frame is requested after its end", recomposer.hasPendingWork)
        }
        assertEquals("frames drawn after its end", 0, draws)
        assertEquals("recomposed after its end", emptyList<String>(), counter.recomposed)
    }

    private fun show() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { scaffold.Content() }
        frames(SETTLE_MILLIS)
        assertNull("before its rules are known", fall)
    }

    /** The list shows chats: the snow follows its rules from now on. */
    private fun follow() = change { scaffold.follow() }

    private fun start() {
        follow()
        assertNotNull("it starts", fall)
    }

    /** The snow that has just started shows, compared with the screen [without] it, but never behind a text. */
    private fun assertShowsClearOfTexts(without: PixelMap) {
        val texts = HEADER_TEXTS.map { boundsOf(it) }
        val sheet = with(composeRule.density) { listTop().roundToPx() }
        var shown = 0
        repeat(SNOWFALL_MILLIS / SAMPLE_MILLIS - 1) {
            frames(SAMPLE_MILLIS)
            val changed = without.changedIn(pixels())
            shown = maxOf(shown, changed.size)
            val behind = changed.filter { (x, y) -> y >= sheet || texts.any { it.holds(x, y) } }
            assertEquals("behind a text after ${fall?.time} ms", emptyList<Pair<Int, Int>>(), behind)
        }
        assertTrue("snow shows: $shown pixels at most", shown > MIN_SHOWN)
    }

    private fun change(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        // What the main thread was sent, too: the real rules hear of a setting through it.
        composeRule.waitForIdle()
        frames(START_MILLIS)
    }

    /** Lets the main thread do what is waiting, but draws no frame, as in an app out of sight. */
    private fun withoutFrames() {
        Snapshot.sendApplyNotifications()
        composeRule.runOnUiThread { composeRule.mainClock.scheduler.runCurrent() }
    }

    private fun frames(millis: Int) = composeRule.mainClock.advanceTimeBy(millis.toLong())

    private fun scroll(distance: Float) {
        composeRule.onNode(hasTestTag(LIST)).performTouchInput {
            down(center)
            moveBy(Offset(0f, distance * height))
            up()
        }
        frames(START_MILLIS)
    }

    private fun assertStaysAway(why: String) {
        frames(SETTLE_MILLIS)
        assertNull(why, fall)
        assertEquals(why, 0, scaffold.starts)
    }

    /** It does not start after [hold], and does after [release]. */
    private fun assertWaitsFor(
        hold: () -> Unit,
        release: () -> Unit,
    ) {
        hold()
        show()
        follow()
        assertStaysAway("held")

        change(release)
        frames(SETTLE_MILLIS)
        assertNotNull("released", fall)
    }

    /** [change] fades the snow that falls out, over some frames, and it does not come back. */
    private fun assertEnds(change: () -> Unit) {
        show()
        start()
        frames(MIDDLE_MILLIS)
        val falling = checkNotNull(fall)

        composeRule.runOnUiThread(change)
        Snapshot.sendApplyNotifications()
        frames(START_MILLIS)
        assertTrue("fading: ${falling.visibility}", falling.visibility < 1f)
        frames(SETTLE_MILLIS)
        assertNull("faded out", fall)

        frames(SNOWFALL_MILLIS)
        assertNull("in the same opening", fall)
        assertEquals(1, scaffold.starts)
    }

    /** Every node that says or does something, and where it is. A clipped layer's node has its shape alone. */
    private fun nodes(): List<Pair<Int, Rect>> =
        composeRule
            .onRoot(useUnmergedTree = true)
            .fetchSemanticsNode()
            .withChildren()
            .filter { node -> node.config.any { (property, _) -> property != SemanticsProperties.Shape } }
            .map { it.id to it.boundsInRoot }

    private fun SemanticsNode.withChildren(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.withChildren() }

    private fun pixels(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    private fun PixelMap.changedIn(other: PixelMap): List<Pair<Int, Int>> =
        (0 until height step 2).flatMap { y ->
            (0 until width step 2).mapNotNull { x -> (x to y).takeIf { this[x, y] != other[x, y] } }
        }

    private fun boundsOf(text: SemanticsMatcher): Rect =
        composeRule.onNode(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun Rect.holds(
        x: Int,
        y: Int,
    ) = x >= left && x < right && y >= top && y < bottom

    private fun listTop() = composeRule.onNode(hasTestTag(LIST)).getUnclippedBoundsInRoot().top

    private companion object {
        const val LIST = "chat_list"
        const val UP = -0.4f
        const val DOWN = 0.8f
        const val START_MILLIS = 100
        const val MARGIN_MILLIS = 200
        const val SETTLE_MILLIS = 1_000
        const val MIDDLE_MILLIS = 2_000
        const val SAMPLE_MILLIS = 250
        const val IDLE_FRAMES = 60
        const val MIN_SHOWN = 500
        val HEADER_TEXTS =
            listOf(
                hasText("Chats"),
                hasText("12 unread"),
                hasContentDescription("Work hours", substring = true),
                hasContentDescription("Mentions & replies", substring = true),
            )
    }
}
