package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * A folder tab's width moves with its badge (#1392): as the badge comes, goes or gets another digit, a little in each
 * frame and never at once, so the tabs after it do not jump.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabBadgeWidthTest {
    private val motion =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = motion)

    private var unread by mutableIntStateOf(0)
    private var style by mutableStateOf(FolderTabStyle.Text)

    /** Another one composes the tabs anew. */
    private var fresh by mutableIntStateOf(0)

    @Test
    fun `the tab grows as its badge comes`() = assertWidthMoves(from = 0, to = 3)

    @Test
    fun `it shrinks as its badge goes`() = assertWidthMoves(from = 3, to = 0)

    @Test
    fun `it grows with a second digit`() = assertWidthMoves(from = 9, to = 10)

    @Test
    fun `it grows with a third digit`() = assertWidthMoves(from = 99, to = 100)

    @Test
    fun `it shrinks as a digit goes`() = assertWidthMoves(from = 10, to = 9)

    @Test
    fun `with icons before the names too`() = assertWidthMoves(from = 0, to = 10, FolderTabStyle.IconAndText)

    @Test
    fun `with icons alone, as three digits come`() = assertWidthMoves(from = 0, to = 100, FolderTabStyle.Icon)

    @Test
    fun `with icons alone, as three digits go`() = assertWidthMoves(from = 100, to = 0, FolderTabStyle.Icon)

    @Test
    fun `with icons alone, with a third digit`() = assertWidthMoves(from = 99, to = 100, FolderTabStyle.Icon)

    @Test
    fun `it goes on from where it is as the next counts come while the last one still rolls`() {
        unread = 9
        setTabs()
        val widths = mutableListOf(width(WORK))
        val atRest = listOf(1_000, 9).map { widthsAfter(it).last() }

        listOf(10, 100, 9, 1_000, 10, 9).forEach { widths += widthsAfter(it, FRAMES_TO_NEXT) }
        widths += widthsAfter(1_000)

        val steps = widths.zipWithNext { a, b -> abs(b - a) }
        assertEquals("$widths", atRest.first(), widths.last())
        assertTrue("$widths", widths.distinct().size > FRAMES_TO_NEXT)
        assertTrue("$widths", steps.max() <= (atRest.first() - atRest.last()) / 2)
    }

    @Test
    fun `with reduced motion it has its new width at once`() {
        motion.scaleFactor = 0f
        setTabs()

        listOf(3, 10, 0).forEach { count ->
            val widths = widthsAfter(count)

            assertEquals("$count: $widths", 1, widths.drop(FRAMES_TO_COMPOSE).distinct().size)
        }
    }

    @Test
    fun `a scrolled row stays where it is`() {
        setTabs()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeLeft(startX = centerX, endX = centerX - 100f) }
        composeRule.waitForIdle()
        val scrolled = scrolled()
        assertTrue("$scrolled", scrolled > 0f)

        listOf(3, 10, 0).forEach { count ->
            widthsAfter(count) { assertEquals("$count", scrolled, scrolled()) }
        }
    }

    @Test
    fun `the other tabs do not compose again`() {
        setTabs()
        val counter = RecompositionCounter().apply { composeRule.runOnIdle(::start) }
        // It counts what it has seen before.
        widthsAfter(1)

        listOf(3, 10, 0, 100).forEach { count ->
            counter.reset()
            widthsAfter(count)

            // The changed one, once: nothing composes for a frame of the animation. The buttons in the tabs, as the
            // counter also counts a tab that its row calls again and that skips.
            assertEquals("$count", 1, counter.recomposedOwn.count { it.endsWith("FolderTabsKt.FolderToggleButton") })
        }
    }

    @Test
    fun `at rest it is as wide as a tab that had the count from the start`() {
        setTabs()
        val widths = listOf(3, 10, 100, 9, 0, 99).associateWith { widthsAfter(it).last() }

        widths.forEach { (count, width) ->
            unread = count
            fresh++
            composeRule.waitForIdle()

            assertEquals("$count", width(WORK), width)
        }
    }

    private fun assertWidthMoves(
        from: Int,
        to: Int,
        tabStyle: FolderTabStyle = FolderTabStyle.Text,
    ) {
        unread = from
        style = tabStyle
        setTabs()
        val before = width(WORK)
        val next = width("Family")

        val widths = widthsAfter(to) { assertEquals("The next tab", next, width("Family")) }

        val change = widths.last() - before
        val steps = (listOf(before) + widths).zipWithNext { a, b -> b - a }
        assertTrue("From $before: $widths", change != 0 && (change > 0) == (to > from))
        assertTrue("From $before: $widths", steps.maxOf(::abs) <= abs(change) / 2)
    }

    /** The changed tab's width in each of [frames] after its count became [count], by default until it is at rest. */
    private fun widthsAfter(
        count: Int,
        frames: Int = FRAMES,
        onFrame: () -> Unit = {},
    ): List<Int> {
        composeRule.mainClock.autoAdvance = false
        unread = count
        Snapshot.sendApplyNotifications()
        val widths =
            List(frames) {
                composeRule.mainClock.advanceTimeByFrame()
                onFrame()
                width(WORK)
            }
        if (frames < FRAMES) return widths
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals("At rest", widths.last(), width(WORK))
        return widths
    }

    private fun setTabs() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalChatSwipes provides ChatSwipes(folderTabStyle = style)) {
                    key(fresh) {
                        FolderTabs(
                            tabs =
                                persistentListOf(
                                    FolderTab.AllChats(unreadCount = 4),
                                    FolderTab.Folder(1, WORK, unreadCount = unread),
                                    FolderTab.Folder(2, "Family", unreadCount = 0),
                                    FolderTab.Folder(3, "Channels I read every day", unreadCount = 2),
                                ),
                            selectedFolderId = null,
                            onSelect = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun width(title: String): Int =
        composeRule
            .onNode(
                hasContentDescription(title, substring = true) and
                    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
            ).fetchSemanticsNode()
            .size.width

    private fun scrolled(): Float =
        composeRule
            .onNode(hasScrollAction())
            .fetchSemanticsNode()
            .config[SemanticsProperties.HorizontalScrollAxisRange]
            .value()

    private companion object {
        const val WORK = "Work"

        /** Enough for the springs to settle. */
        const val FRAMES = 60

        /** Few enough for a count to come while the last one is on its way. */
        const val FRAMES_TO_NEXT = 6

        /** The frame that composes the change, and the one that ends its animations at once. */
        const val FRAMES_TO_COMPOSE = 2
    }
}
