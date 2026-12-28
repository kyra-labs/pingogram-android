package dev.kyralabs.pingogram.feature.settings.ui.folders

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.preview.ChatFoldersPreviewStates
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The "Folder tabs" row of the Chat folders page (owner decision 2026-12-28): it names what the tabs show and opens
 * the folder tabs' own page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatFoldersScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatFoldersEvent>()
    private var openedFolderTabs = 0

    private fun setScreen(tabs: ChatListSettings? = ChatListSettings()) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ChatFoldersScreen(
                    state = ChatFoldersPreviewStates.content,
                    onEvent = { events += it },
                    onOpenFolder = {},
                    onBack = {},
                    tabs = tabs,
                    onOpenFolderTabs = { openedFolderTabs++ },
                )
            }
        }
    }

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private fun scrollTo(key: String) = composeRule.onNode(hasScrollToKeyAction()).performScrollToKey(key)

    private fun tabsRow() = composeRule.onNode(hasText(string(R.string.settings_folder_tabs)) and hasClickAction())

    private fun assertRowSummary(
        style: FolderTabStyle,
        @StringRes summary: Int,
    ) {
        setScreen(tabs = ChatListSettings(folderTabStyle = style))

        scrollTo("folderTabs")

        tabsRow().assert(hasText(string(summary)))
    }

    @Test
    fun `the Folder tabs row says Names while the tabs show names`() =
        assertRowSummary(FolderTabStyle.Text, R.string.settings_folder_tabs_text)

    @Test
    fun `the Folder tabs row says icons and names while the tabs show both`() =
        assertRowSummary(FolderTabStyle.IconAndText, R.string.settings_folder_tabs_icon_and_text)

    @Test
    fun `the Folder tabs row says Icons while the tabs show icons alone`() =
        assertRowSummary(FolderTabStyle.Icon, R.string.settings_folder_tabs_icon)

    @Test
    fun `a tap on the Folder tabs row opens its page once and changes nothing`() {
        setScreen()

        scrollTo("folderTabs")
        tabsRow().performClick()

        assertEquals(1, openedFolderTabs)
        assertEquals(emptyList<ChatFoldersEvent>(), events)
    }

    @Test
    fun `the Folder tabs row has a name and a large enough touch target`() {
        setScreen()

        scrollTo("folderTabs")

        composeRule.assertAccessible()
    }

    @Test
    @Config(qualifiers = TALL)
    fun `the folder tabs' switches are no longer on the page`() {
        setScreen()

        tabsRow().assertExists()
        listOf(
            R.string.settings_edit_folders_button,
            R.string.settings_folder_tabs_at_bottom,
            R.string.settings_folder_tab_counters,
            R.string.settings_folder_tab_counters_include_muted,
        ).forEach { composeRule.onNodeWithText(string(it)).assertDoesNotExist() }
    }

    @Test
    @Config(qualifiers = TALL)
    fun `the Folder tabs row waits for the settings to be read`() {
        setScreen(tabs = null)

        composeRule.onNodeWithText(string(R.string.settings_chat_folders_section_recommended)).assertExists()
        composeRule.onNodeWithText(string(R.string.settings_folder_tabs)).assertDoesNotExist()
    }
}

/** A phone tall enough for the whole page, so that a row that is not there is not merely scrolled away. */
private const val TALL = "w360dp-h2000dp"
