package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Folder tabs page (owner decision 2026-12-28): what the tabs show, and the Edit folders button, the tabs' place
 * and the unread counters as switch rows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabsScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<FolderTabsEvent>()

    private fun setScreen(state: FolderTabsUiState = FolderTabsUiState.Content(ChatListSettings())) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                FolderTabsScreen(state, onEvent = { events += it }, onBack = {})
            }
        }
    }

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private fun switchRow(
        @StringRes title: Int,
    ) = composeRule.onNode(
        hasText(string(title)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
    )

    private fun on() = SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On)

    private fun off() = SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off)

    @Test
    fun `picking what the tabs show saves it`() {
        setScreen()

        composeRule.onNodeWithText(string(R.string.settings_folder_tabs_icon)).performScrollTo().performClick()

        assertEquals(listOf(FolderTabsEvent.SetStyle(FolderTabStyle.Icon)), events)
    }

    @Test
    fun `the Edit folders button row is a switch, on at first, whose tap turns the button off`() {
        setScreen()

        switchRow(R.string.settings_edit_folders_button)
            .performScrollTo()
            .assert(on())
            .assert(hasText(string(R.string.settings_edit_folders_button_summary)))
            .performClick()

        assertEquals(listOf(FolderTabsEvent.SetShowEditButton(false)), events)
    }

    @Test
    fun `the Show tabs at bottom row is a switch, off at first, whose tap moves tabs to bottom`() {
        setScreen()

        switchRow(R.string.settings_folder_tabs_at_bottom)
            .performScrollTo()
            .assert(off())
            .assert(hasText(string(R.string.settings_folder_tabs_at_bottom_summary)))
            .performClick()

        assertEquals(listOf(FolderTabsEvent.SetAtBottom(true)), events)
    }

    @Test
    fun `the Unread counters row is a switch, on at first, whose tap hides the counts`() {
        setScreen()

        switchRow(R.string.settings_folder_tab_counters)
            .performScrollTo()
            .assert(on())
            .assert(hasText(string(R.string.settings_folder_tab_counters_summary)))
            .performClick()

        assertEquals(listOf(FolderTabsEvent.SetShowCounters(false)), events)
    }

    @Test
    fun `the Include muted chats row is a switch when counters are on, off at first, whose tap includes muted`() {
        setScreen()

        switchRow(R.string.settings_folder_tab_counters_include_muted)
            .performScrollTo()
            .assert(off())
            .assert(hasText(string(R.string.settings_folder_tab_counters_include_muted_summary)))
            .performClick()

        assertEquals(listOf(FolderTabsEvent.SetCountersIncludeMuted(true)), events)
    }

    @Test
    fun `the Include muted chats row is hidden while Unread counters are off`() {
        setScreen(FolderTabsUiState.Content(ChatListSettings(showFolderTabCounters = false)))

        switchRow(R.string.settings_folder_tab_counters).assertExists()
        composeRule
            .onNodeWithText(string(R.string.settings_folder_tab_counters_include_muted))
            .assertDoesNotExist()
    }

    @Test
    fun `the page waits for the settings to be read`() {
        setScreen(FolderTabsUiState.Loading)

        listOf(
            R.string.settings_folder_tabs_icon,
            R.string.settings_edit_folders_button,
            R.string.settings_folder_tabs_at_bottom,
            R.string.settings_folder_tab_counters,
            R.string.settings_folder_tab_counters_include_muted,
        ).forEach { composeRule.onNodeWithText(string(it)).assertDoesNotExist() }
    }

    @Test
    fun `every control of the page has a name and a large enough touch target`() {
        setScreen()

        composeRule.assertAccessible()
    }
}
