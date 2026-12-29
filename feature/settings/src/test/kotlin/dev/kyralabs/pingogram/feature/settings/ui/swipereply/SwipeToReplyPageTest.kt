package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The Swipe to reply page (`REQUIREMENTS.md` FR-X33): its choices by their directions, and what picking one does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SwipeToReplyPageTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var direction by mutableStateOf(SwipeToReplyDirection.TowardEnd)
    private val events = mutableListOf<SwipeToReplyPageEvent>()
    private val ticks = mutableListOf<HapticFeedbackType>()
    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }

    private fun setPage(layoutDirection: LayoutDirection = LayoutDirection.Ltr) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalHapticFeedback provides haptics,
                    LocalLayoutDirection provides layoutDirection,
                ) {
                    SwipeToReplyPage(
                        state = SwipeToReplyPageUiState(direction),
                        onEvent = {
                            events += it
                            direction = (it as SwipeToReplyPageEvent.SetDirection).direction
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
    ) = composeRule.onNode(isChoice and hasText(string(name)))

    private val right get() = choice(R.string.settings_swipe_right)
    private val left get() = choice(R.string.settings_swipe_left)
    private val off get() = choice(R.string.settings_swipe_to_reply_off)

    @Test
    fun `one radio group, the swipe toward the end first, and how to reply while it is off`() {
        setPage()

        val group = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)
        composeRule.onAllNodes(isChoice and hasAnyAncestor(group)).assertCountEquals(3)
        right.assertIsSelected()
        assertTrue(right.getBoundsInRoot().top < left.getBoundsInRoot().top)
        assertTrue(left.getBoundsInRoot().top < off.getBoundsInRoot().top)
        off.assert(hasText(string(R.string.settings_swipe_to_reply_off_text)))
        composeRule.onNodeWithText(string(R.string.settings_swipe_to_reply_info)).performScrollTo().assertExists()
        composeRule.assertAccessible()
    }

    @Test
    fun `right to left, the swipe toward the end is the one left, and still first`() {
        setPage(LayoutDirection.Rtl)

        left.assertIsSelected()
        assertTrue(left.getBoundsInRoot().top < right.getBoundsInRoot().top)
        right.performClick()

        assertEquals(listOf(SwipeToReplyPageEvent.SetDirection(SwipeToReplyDirection.TowardStart)), events)
    }

    @Test
    fun `picking another choice saves it with a tick, picking it again does neither`() {
        setPage()

        left.performClick()
        right.assertIsNotSelected()
        left.assertIsSelected().performClick()
        off.performClick()

        val picked = listOf(SwipeToReplyDirection.TowardStart, SwipeToReplyDirection.Off)
        assertEquals(picked.map { SwipeToReplyPageEvent.SetDirection(it) }, events)
        assertEquals(List(picked.size) { HapticFeedbackType.SegmentTick }, ticks)
    }
}
