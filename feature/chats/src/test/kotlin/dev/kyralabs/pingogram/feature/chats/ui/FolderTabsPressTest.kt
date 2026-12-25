package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Badge
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.testing.assertPressKeepsContents
import dev.kyralabs.pingogram.core.testing.onEachFrameOfPress
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a press on a folder tab leaves of the others (`docs/DESIGN_SYSTEM.md` §6 "Folder tabs"): it takes room from its
 * neighbours' padding only, so their names, icons and badges stay whole in every frame, and the row as wide as before.
 * For each of the three tab styles.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1600dp-h500dp-mdpi")
class FolderTabsPressTest(
    private val style: FolderTabStyle,
) {
    private val motion =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = motion)

    @Test
    fun `the other tabs keep their names and badges whole`() {
        setTabs()

        pressFirstMiddleAndLast()
    }

    @Test
    fun `right to left they keep them too`() {
        setTabs(layoutDirection = LayoutDirection.Rtl)

        pressFirstMiddleAndLast()
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at twice the font size they keep them too`() {
        setTabs()

        pressFirstMiddleAndLast()
    }

    @Test
    fun `with reduced motion they keep them too, and the press shows at once`() {
        motion.scaleFactor = 0f
        setTabs()

        pressFirstMiddleAndLast()
        val widths = mutableSetOf<Int>()
        composeRule.onEachFrameOfPress(Tabs, MIDDLE) { widths += tabs()[MIDDLE].size.width }
        assertEquals("At rest and pressed: $widths", 2, widths.size)
    }

    @Test
    fun `a tab between two pressed ones keeps them too`() {
        setTabs()

        composeRule.assertPressKeepsContents(Tabs, MIDDLE - 1, MIDDLE + 1)
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `a press does not move the scroll`() {
        setTabs(selected = TITLES.lastIndex)
        val start = tabs().first().positionInRoot.x
        val end = tabs().last().let { it.positionInRoot.x + it.size.width }

        composeRule.onEachFrameOfPress(Tabs, TITLES.lastIndex) { frame ->
            assertEquals("Frame $frame", start, tabs().first().positionInRoot.x, 0f)
            assertEquals("Frame $frame", end, tabs().last().let { it.positionInRoot.x + it.size.width }, 0f)
        }
    }

    @Test
    fun `a badge is whole and on one line, whatever its count`() {
        setTabs()

        checkBadges()
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `a badge is whole and on one line at twice the font size`() {
        setTabs()

        checkBadges()
    }

    private fun pressFirstMiddleAndLast() =
        listOf(0, MIDDLE, TITLES.lastIndex).forEach { composeRule.assertPressKeepsContents(Tabs, it) }

    /** Each badge of a tab that is not selected is as large as the same badge alone. */
    private fun checkBadges() {
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        val tabs = tabs()
        (1..TITLES.lastIndex).filter { COUNTS[it] > 0 }.forEach { tab ->
            val alone = composeRule.onNodeWithTag("${COUNTS[tab]}").fetchSemanticsNode().boundsInRoot
            assertEquals("${COUNTS[tab]}", image.badgeIn(alone), image.badgeIn(tabs[tab].boundsInRoot))
        }
    }

    /** The size of the badge within [bounds]: the only thing there in [badgeColor]. */
    private fun PixelMap.badgeIn(bounds: Rect): IntSize {
        val xs = bounds.left.toInt() until bounds.right.toInt()
        val ys = bounds.top.toInt() until bounds.bottom.toInt()
        val columns = xs.filter { x -> ys.any { y -> this[x, y] == badgeColor } }
        val rows = ys.filter { y -> xs.any { x -> this[x, y] == badgeColor } }
        return IntSize(columns.last() - columns.first() + 1, rows.last() - rows.first() + 1)
    }

    private fun tabs() = composeRule.onAllNodes(Tabs).fetchSemanticsNodes()

    private var badgeColor = Color.Unspecified

    private fun setTabs(
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        selected: Int = 0,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                badgeColor = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(
                    LocalChatSwipes provides ChatSwipes(folderTabStyle = style),
                    LocalLayoutDirection provides layoutDirection,
                    LocalRippleConfiguration provides null,
                ) {
                    Column {
                        FolderTabs(TABS, selectedFolderId = selected.takeIf { it > 0 }, onSelect = {})
                        COUNTS.distinct().forEach { count ->
                            Badge(Modifier.testTag("$count"), containerColor = badgeColor) {
                                Text("$count", softWrap = false)
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun styles(): List<Array<Any>> = FolderTabStyle.entries.map { arrayOf(it) }

        private val Tabs = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        private const val MIDDLE = 2
        private val TITLES = listOf("All chats", "Personal", "Work", "Family", "Prizes", "News")
        private val COUNTS = listOf(286, 34, 286, 0, 12_345, 3)
        private val TABS =
            TITLES
                .mapIndexed { index, title ->
                    if (index == 0) FolderTab.AllChats(COUNTS[0]) else FolderTab.Folder(index, title, COUNTS[index])
                }.toImmutableList()
    }
}
