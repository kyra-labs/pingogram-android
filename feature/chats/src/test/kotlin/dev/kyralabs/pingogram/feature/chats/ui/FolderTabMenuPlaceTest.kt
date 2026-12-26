package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where a held folder tab's menu is ([FolderTabMenuAnchor], #1392): the tab is larger while it is held, but its menu
 * opens at the tab's place at rest, and does not move as the tab springs back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabMenuPlaceTest {
    private val motion =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = motion)

    @Test
    fun `the menu is at the tab's place at rest from its first frame`() {
        setTabs("Work", "Family", "News")

        assertMenuAtRest("Family")
    }

    @Test
    fun `right to left too`() {
        setTabs("Work", "Family", "News", layoutDirection = LayoutDirection.Rtl)

        assertMenuAtRest("Family")
    }

    @Test
    fun `the last tab's too`() {
        setTabs("Work", "Family")

        assertMenuAtRest("Family")
    }

    @Test
    fun `right to left the last tab's too`() {
        setTabs("Work", "Family", layoutDirection = LayoutDirection.Rtl)

        assertMenuAtRest("Family")
    }

    @Test
    fun `in a scrolled row too`() {
        setTabs(*LONG)
        tab(LONG[3]).performScrollTo()

        assertMenuAtRest(LONG[3])
    }

    @Test
    fun `right to left in a scrolled row too`() {
        setTabs(*LONG, layoutDirection = LayoutDirection.Rtl)
        tab(LONG[3]).performScrollTo()

        assertMenuAtRest(LONG[3])
    }

    @Test
    fun `with reduced motion too`() {
        motion.scaleFactor = 0f
        setTabs("Work", "Family", "News")

        assertMenuAtRest("Family")
    }

    @Test
    fun `when the bar gets wider or narrower, the open menu stays below its tab`() {
        setTabs("Work", "Family", "News")

        assertMenuFollowsTheBar()
    }

    @Test
    fun `right to left it does too`() {
        setTabs("Work", "Family", "News", layoutDirection = LayoutDirection.Rtl)

        assertMenuFollowsTheBar()
    }

    private fun assertMenuFollowsTheBar() {
        tab("Family").performTouchInput { longClick() }
        composeRule.waitForIdle()

        listOf(NARROW, Dp.Unspecified).forEach { newWidth ->
            width = newWidth
            composeRule.waitForIdle()

            val (tab, menu) = place(tab("Family")) to place(menu())
            // Its start is at the tab's start; right to left, that is the right side.
            assertTrue("$menu below $tab", menu.left == tab.left || menu.right == tab.right)
        }
    }

    @Test
    fun `no tab composes again for the menu`() {
        setTabs("Work", "Family", "News")
        val counter = RecompositionCounter().apply { composeRule.runOnIdle(::start) }

        tab("Family").performMouseInput { rightClick() }
        composeRule.waitForIdle()

        assertEquals(1, menuItems().size)
        assertEquals(emptyList<String>(), counter.recomposedOwn.filter { "FolderTabsKt" in it })
    }

    /**
     * Holds the tab [title] until its menu is open, and lets it go: in every frame, the menu is where a right click
     * opens it, which does not press the tab.
     */
    private fun assertMenuAtRest(title: String) {
        val rest = place(tab(title))
        tab(title).performMouseInput { rightClick() }
        composeRule.waitForIdle()
        val menuAtRest = place(menu())
        assertEquals("The tab is at rest", rest, place(tab(title)))
        menuItem().performClick()
        composeRule.waitForIdle()
        assertEquals(0, menuItems().size)

        val places = placesWhileHeld(title)

        assertNotEquals("The held tab is larger", rest.width, places.first().tab.width)
        assertEquals("It springs back", rest, places.last().tab)
        assertEquals(listOf(menuAtRest), places.map { it.menu }.distinct())
    }

    /** The tab and its menu in every frame from the menu's first on. */
    private fun placesWhileHeld(title: String): List<Places> {
        composeRule.mainClock.autoAdvance = false
        tab(title).performTouchInput { down(center) }
        while (menuItems().isEmpty()) composeRule.mainClock.advanceTimeByFrame()
        val places = mutableListOf<Places>()

        fun frames() =
            repeat(FRAMES) {
                places += Places(place(tab(title)), place(menu()))
                composeRule.mainClock.advanceTimeByFrame()
            }
        frames()
        tab(title).performTouchInput { up() }
        frames()
        composeRule.mainClock.autoAdvance = true
        return places
    }

    private data class Places(
        val tab: Rect,
        val menu: Rect,
    )

    private var width by mutableStateOf(Dp.Unspecified)

    private fun setTabs(
        vararg titles: String,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        val folders = titles.mapIndexed { index, title -> FolderTab.Folder(index + 1, title, unreadCount = 0) }
        val tabs = (listOf(FolderTab.AllChats(unreadCount = 0)) + folders).toImmutableList()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    FolderTabs(
                        tabs = tabs,
                        selectedFolderId = null,
                        onSelect = {},
                        modifier = Modifier.width(width),
                        onEditFolder = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun tab(title: String): SemanticsNodeInteraction =
        composeRule.onNode(
            hasContentDescription(title) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
        )

    private val editFolder get() = composeRule.activity.getString(R.string.chat_list_edit_folder)

    private fun menuItem() = composeRule.onNodeWithText(editFolder)

    /** The menu's window: its entries grow in it as it opens. */
    private fun menu() = composeRule.onNode(isPopup())

    private fun menuItems() = composeRule.onAllNodesWithText(editFolder).fetchSemanticsNodes()

    /** On the screen: the menu is a window of its own. */
    private fun place(node: SemanticsNodeInteraction): Rect =
        node.fetchSemanticsNode().let { Rect(it.positionOnScreen, it.size.toSize()) }

    private companion object {
        /** Folders with long names: more than a compact window shows. */
        val LONG =
            arrayOf(
                "Colleagues from work",
                "Family and close friends",
                "Channels I read every day",
                "Bots and automations",
                "Archive of old projects",
            )

        /** A bar with room for the tabs that is not as wide as the window. */
        val NARROW = 380.dp

        /** Enough for the tab's spring to settle. */
        const val FRAMES = 60
    }
}
