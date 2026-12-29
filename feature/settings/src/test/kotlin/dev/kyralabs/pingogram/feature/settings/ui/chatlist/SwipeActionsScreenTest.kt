package dev.kyralabs.pingogram.feature.settings.ui.chatlist

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Swipe actions page for screen readers: its choices as radio buttons, and nothing of the demos above them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1400dp-xxhdpi")
class SwipeActionsScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the choices are the radio buttons of each side, the demos are not read`() {
        show(SwipeActionsPreviewStates.content)

        composeRule.onAllNodes(isRadioButton).assertCountEquals(SwipeAction.entries.size * 2)
        composeRule.onAllNodes(isRadioButton and isSelected()).assertCountEquals(2)
        choice(SwipeAction.Read, SwipeSide.End).assertIsSelected()
        choice(SwipeAction.Archive, SwipeSide.Start).assertIsSelected()
        for (drawn in listOf(R.string.settings_swipe_short_read, R.string.settings_swipe_short_archive)) {
            val text = composeRule.activity.getString(drawn)
            composeRule.onAllNodesWithText(text).assertCountEquals(0)
        }
    }

    @Test
    fun `while swiping changes folders no choice can be picked`() {
        show(SwipeActionsPreviewStates.changesFolder)

        for (action in SwipeAction.entries) {
            for (side in SwipeSide.entries) choice(action, side).assertIsNotEnabled()
        }
    }

    private fun show(state: SwipeActionsUiState) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { SwipeActionsScreen(state, onEvent = {}, onBack = {}) }
        }

    /** The radio button of [action] in the group of [side], the swipe toward the end first. */
    private fun choice(
        action: SwipeAction,
        side: SwipeSide,
    ) = composeRule.onAllNodes(
        isRadioButton and hasText(composeRule.activity.getString(action.labelRes())),
    )[side.ordinal]

    private companion object {
        val isRadioButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    }
}
