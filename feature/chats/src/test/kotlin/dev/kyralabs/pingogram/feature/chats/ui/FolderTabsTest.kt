package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.collections.immutable.ImmutableList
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
 * The folder tabs as a Material 3 Expressive button group (FR-L3, `docs/DESIGN_SYSTEM.md` §6): every folder stays a
 * tab when they do not fit, the selected one always in view, and a pressed tab grows while its neighbours shrink.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val selected = mutableListOf<Int?>()

    @Test
    fun `folders that do not fit stay tabs, reached by scrolling`() {
        setTabs(LONG_TABS)

        tab("Archive of old projects").performScrollTo().assertIsDisplayed().performClick()
        tab("All chats").performScrollTo().assertIsDisplayed()

        assertEquals(listOf<Int?>(5), selected)
    }

    @Test
    fun `bar fills a compact window`() {
        setTabs(
            persistentListOf(FolderTab.AllChats(0), FolderTab.Folder(id = 1, title = "Personal", unreadCount = 0)),
        )

        assertEquals(windowWidth(), barWidth())
    }

    @Test
    @Config(qualifiers = "w500dp-h891dp-xxhdpi")
    fun `bar fills a wide window`() {
        setTabs(
            persistentListOf(FolderTab.AllChats(0), FolderTab.Folder(id = 1, title = "Personal", unreadCount = 0)),
        )

        assertEquals(windowWidth(), barWidth())
    }

    @Test
    fun `with two folders Edit folders sits at the bar's end, the tabs at its start`() {
        setTabs(TWO_FOLDERS, canEditFolders = true)

        assertEquals(bar().right - inset(), editFolders().right, 1f)
        assertEquals(bar().left + inset(), bounds(tab("All chats")).left, 1f)
    }

    @Test
    fun `right to left too Edit folders sits at the bar's end, the tabs at its start`() {
        setTabs(TWO_FOLDERS, canEditFolders = true, layoutDirection = LayoutDirection.Rtl)

        assertEquals(bar().left + inset(), editFolders().left, 1f)
        assertEquals(bar().right - inset(), bounds(tab("All chats")).right, 1f)
    }

    @Test
    fun `without Edit folders the bar is as wide, and the tabs start at its start`() {
        setTabs(TWO_FOLDERS, canEditFolders = true, editFoldersButton = false)

        composeRule.onNodeWithContentDescription(string(R.string.chat_list_edit_folders)).assertDoesNotExist()
        assertEquals(windowWidth(), barWidth())
        assertEquals(bar().left + inset(), bounds(tab("All chats")).left, 1f)
    }

    @Test
    fun `folders that do not fit scroll in the room Edit folders leaves`() {
        setTabs(LONG_TABS, canEditFolders = true)

        assertEquals(bar().right - inset(), editFolders().right, 1f)
        assertEquals(bar().left + inset(), bounds(tab("All chats")).left, 1f)
        tab("Archive of old projects").performScrollTo()
        assertEquals(editFolders().left, bounds(tab("Archive of old projects")).right, 1f)
    }

    @Test
    fun `a tab's menu opens below that tab`() {
        setTabs(TWO_FOLDERS, canEditFolders = true)

        tab("Work").performTouchInput { longClick() }

        val (tab, menu) = tabAndMenu()
        assertTrue("$menu below $tab", menu.top >= tab.bottom)
        assertTrue("$menu starts with $tab", abs(menu.left - tab.left) <= inset())
    }

    @Test
    fun `right to left too a tab's menu opens below that tab`() {
        setTabs(TWO_FOLDERS, canEditFolders = true, layoutDirection = LayoutDirection.Rtl)

        tab("Work").performTouchInput { longClick() }

        val (tab, menu) = tabAndMenu()
        assertTrue("$menu below $tab", menu.top >= tab.bottom)
        assertTrue("$menu starts with $tab", abs(menu.right - tab.right) <= inset())
    }

    @Test
    fun `the selected folder is brought into view, at once and when another is selected`() {
        setTabs(LONG_TABS, selectedFolderId = 5)
        tab("Archive of old projects").assertIsDisplayed()

        selectedFolderId = null
        composeRule.waitForIdle()
        tab("All chats").assertIsDisplayed()

        selectedFolderId = 3
        composeRule.waitForIdle()
        tab("Channels I read every day").assertIsDisplayed()
    }

    @Test
    fun `a pressed tab grows and squeezes its neighbours`() {
        setTabs(
            persistentListOf(
                FolderTab.AllChats(unreadCount = 0),
                FolderTab.Folder(id = 1, title = "Work", unreadCount = 0),
                FolderTab.Folder(id = 2, title = "Family", unreadCount = 0),
            ),
        )
        val before = widths()

        tab("Work").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(PRESS_MILLIS)
        val pressed = widths()
        tab("Work").performTouchInput { up() }

        assertTrue("Work grows: $before → $pressed", pressed[1] > before[1])
        assertTrue("All chats shrinks: $before → $pressed", pressed[0] < before[0])
        assertTrue("Family shrinks: $before → $pressed", pressed[2] < before[2])
        assertEquals("The group keeps its width", before.sum(), pressed.sum())
    }

    @Test
    fun `tapping a tab selects its folder, All chats as null`() {
        setTabs(persistentListOf(FolderTab.AllChats(0), FolderTab.Folder(id = 1, title = "Work", unreadCount = 0)))

        tab("Work").performClick()
        tab("All chats").performClick()

        assertEquals(listOf(1, null), selected)
    }

    @Test
    fun `screen readers hear selected tabs, not checked toggle buttons`() {
        setTabs(
            persistentListOf(FolderTab.AllChats(0), FolderTab.Folder(id = 1, title = "Work", unreadCount = 0)),
            selectedFolderId = 1,
        )

        tab("Work")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
        tab("All chats").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))

        selectedFolderId = null
        composeRule.waitForIdle()
        tab("All chats").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        tab("Work").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    private var selectedFolderId by mutableStateOf<Int?>(null)

    private fun setTabs(
        tabs: ImmutableList<FolderTab>,
        selectedFolderId: Int? = null,
        canEditFolders: Boolean = false,
        editFoldersButton: Boolean = true,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        this.selectedFolderId = selectedFolderId
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalChatSwipes provides ChatSwipes(editFoldersButton = editFoldersButton),
                    LocalLayoutDirection provides layoutDirection,
                ) {
                    FolderTabs(
                        tabs = tabs,
                        selectedFolderId = this.selectedFolderId,
                        onSelect = { selected += it },
                        onEditFolder = if (canEditFolders) ({}) else null,
                    )
                }
            }
        }
    }

    /** A tab, named by its label (and unread count, if any). */
    private fun tab(label: String): SemanticsNodeInteraction =
        composeRule.onNode(
            hasContentDescription(label, substring = true) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
        )

    private fun widths(): List<Int> =
        listOf("All chats", "Work", "Family").map { tab(it).fetchSemanticsNode().size.width }

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun bar() = bounds(composeRule.onNodeWithTag(FOLDER_TABS_SURFACE_TEST_TAG))

    /** "Edit folders" with its touch target, which its outline sits inside. */
    private fun editFolders(): Rect =
        composeRule
            .onNodeWithContentDescription(string(R.string.chat_list_edit_folders))
            .fetchSemanticsNode()
            .touchBoundsInRoot

    /** The padding at the bar's start and end. */
    private fun inset() = with(composeRule.density) { 8.dp.toPx() }

    /** Where the tab "Work" and its menu's one item are on the screen: the menu is a window of its own. */
    private fun tabAndMenu(): Pair<Rect, Rect> {
        val item = composeRule.onNodeWithText(string(R.string.chat_list_edit_folder))
        return onScreen(tab("Work")) to onScreen(item)
    }

    private fun onScreen(node: SemanticsNodeInteraction): Rect =
        node.fetchSemanticsNode().let { Rect(it.positionOnScreen, it.size.toSize()) }

    private fun string(id: Int): String = composeRule.activity.getString(id)

    private fun windowWidth() =
        composeRule
            .onRoot()
            .fetchSemanticsNode()
            .size.width

    private fun barWidth() =
        composeRule
            .onNodeWithTag(FOLDER_TABS_SURFACE_TEST_TAG)
            .fetchSemanticsNode()
            .size.width

    private companion object {
        val TWO_FOLDERS =
            persistentListOf(
                FolderTab.AllChats(unreadCount = 0),
                FolderTab.Folder(id = 1, title = "Work", unreadCount = 0),
                FolderTab.Folder(id = 2, title = "Family", unreadCount = 0),
            )

        /** Six folders with long names: more than a compact window shows. */
        val LONG_TABS =
            persistentListOf(
                FolderTab.AllChats(unreadCount = 0),
                FolderTab.Folder(id = 1, title = "Colleagues from work", unreadCount = 3),
                FolderTab.Folder(id = 2, title = "Family and close friends", unreadCount = 0),
                FolderTab.Folder(id = 3, title = "Channels I read every day", unreadCount = 12),
                FolderTab.Folder(id = 4, title = "Bots and automations", unreadCount = 0),
                FolderTab.Folder(id = 5, title = "Archive of old projects", unreadCount = 1),
            )

        /** Long enough for the press to be reported (it waits for a possible scroll) and its spring to settle. */
        const val PRESS_MILLIS = 1_000L
    }
}
