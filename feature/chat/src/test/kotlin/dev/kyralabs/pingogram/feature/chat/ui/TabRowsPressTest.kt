package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.testing.assertPressKeepsContents
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.interactions.InteractionsTab
import dev.kyralabs.pingogram.feature.chat.ui.interactions.InteractionsTabItem
import dev.kyralabs.pingogram.feature.chat.ui.interactions.InteractionsTabRow
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTab
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTabs
import dev.kyralabs.pingogram.feature.chat.ui.saved.SavedTabsUiState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A press on one of a conversation's tabs, Saved Messages' or the reactions sheet's, leaves the names, reactions and
 * counts of the others whole, as the chat list's folder tabs (`docs/DESIGN_SYSTEM.md` §6 "Folder tabs"). No tab is
 * selected, so all of them are light.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h200dp-mdpi")
class TabRowsPressTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `Saved Messages' other tabs keep their names whole`() = pressEach { SavedTabsRow() }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `Saved Messages' other tabs keep them at twice the font size`() = pressEach { SavedTabsRow() }

    @Test
    fun `the reactions' other tabs keep their labels and counts whole`() = pressEach { ReactionTabs() }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `the reactions' other tabs keep them at twice the font size`() = pressEach { ReactionTabs() }

    private fun pressEach(row: @Composable () -> Unit) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalRippleConfiguration provides null, content = row)
            }
        }
        val tabs = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

        composeRule.onAllNodes(tabs).fetchSemanticsNodes().indices.forEach {
            composeRule.assertPressKeepsContents(tabs, it)
        }
    }

    @Composable
    private fun SavedTabsRow() =
        SavedTabs(
            SavedTabsUiState(
                tabs =
                    persistentListOf(
                        SavedTab(1, UiText.Plain("My notes")),
                        SavedTab(2, UiText.Plain("Android Developers")),
                        SavedTab(3, UiText.Plain("Ada")),
                    ),
                selectedTopicId = null,
            ),
            onSelect = {},
            onNearEnd = {},
        )

    @Composable
    private fun ReactionTabs() =
        InteractionsTabRow(
            tabs =
                persistentListOf(
                    InteractionsTabItem(InteractionsTab.Seen, 1_286),
                    InteractionsTabItem(InteractionsTab.OneReaction(ReactionLabel.Emoji("❤")), 286),
                    InteractionsTabItem(InteractionsTab.OneReaction(ReactionLabel.Emoji("👍")), 34),
                ),
            selected = InteractionsTab.AllReactions,
            onSelect = {},
        )
}
