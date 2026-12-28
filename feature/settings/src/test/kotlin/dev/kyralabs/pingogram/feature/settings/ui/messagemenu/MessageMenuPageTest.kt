package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The Message menu page's choices: how they are read, what a tap does, and how they stand. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MessageMenuPageTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var style by mutableStateOf(MessageMenuStyle.NextToMessage)
    private val events = mutableListOf<MessageMenuPageEvent>()
    private val ticks = mutableListOf<HapticFeedbackType>()
    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }

    private fun setPage() =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    MessageMenuPage(
                        state = MessageMenuPageUiState(style),
                        onEvent = {
                            events += it
                            style = (it as MessageMenuPageEvent.SetStyle).style
                        },
                        onBack = {},
                    )
                }
            }
        }

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private val isChoice = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private fun choice(
        @StringRes name: Int,
    ) = composeRule.onNode(isChoice and hasContentDescription(string(name)))

    private val beside get() = choice(R.string.settings_message_menu_next_to_message)
    private val bottom get() = choice(R.string.settings_message_menu_from_bottom)

    @Test
    fun `one radio group reads each choice with its name and its text`() {
        setPage()

        val group = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)
        composeRule.onAllNodes(isChoice and hasAnyAncestor(group)).assertCountEquals(2)
        val spoken = beside.fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(
            listOf(
                string(R.string.settings_message_menu_next_to_message),
                string(R.string.settings_message_menu_next_to_message_text),
            ),
            spoken,
        )
        bottom.assert(hasContentDescription(string(R.string.settings_message_menu_from_bottom_text)))
        // The text below is what the chosen button already said.
        composeRule.onNodeWithText(string(R.string.settings_message_menu_next_to_message_text)).assertDoesNotExist()
        composeRule.assertAccessible()
    }

    @Test
    fun `picking the other choice saves it with a tick, picking it again does neither`() {
        setPage()
        beside.assertIsSelected()

        bottom.performClick()
        beside.assertIsNotSelected()
        bottom.assertIsSelected().performClick()

        assertEquals(listOf(MessageMenuPageEvent.SetStyle(MessageMenuStyle.FromBottom)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), ticks)
    }

    @Test
    fun `the footer says when the menu always opens from the bottom`() {
        setPage()

        composeRule.onNodeWithText(string(R.string.settings_message_menu_info)).performScrollTo().assertExists()
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at 200 percent font scale the choices stand below each other`() {
        setPage()

        assertTrue(bottom.getBoundsInRoot().top >= beside.getBoundsInRoot().bottom)
        composeRule.assertAccessible()
    }

    @Test
    @Config(qualifiers = "w220dp-h640dp-xxhdpi")
    fun `where a name does not fit in two lines the choices stand below each other`() {
        setPage()

        assertTrue(bottom.getBoundsInRoot().top >= beside.getBoundsInRoot().bottom)
    }

    @Test
    fun `beside each other, the choices' radio buttons are at one height`() {
        setPage()

        assertEquals(beside.getBoundsInRoot().bottom, bottom.getBoundsInRoot().bottom)
        assertEquals(beside.getBoundsInRoot().top, bottom.getBoundsInRoot().top)
    }
}
