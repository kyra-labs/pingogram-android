package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The avatar's place beside a bubble with a name above it and a label below ([BubbleBottom]), and what it costs. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubbleBottomTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var bubbleHeight by mutableIntStateOf(100)
    private var labelHeight by mutableIntStateOf(80)
    private var measures = 0

    @Test
    fun `a new row is measured once`() {
        composeRule.setContent { PingogramTheme(dynamicColor = false) { MessageRow() } }

        assertAvatarAtBubbleBottom()
        assertEquals(1, measures)
    }

    @Test
    fun `in a shared transition layout, a new row is measured once ahead and once as it is`() {
        composeRule.setContent { PingogramTheme(dynamicColor = false) { SharedTransitionLayout { MessageRow() } } }

        assertAvatarAtBubbleBottom()
        assertEquals(2, measures)
    }

    @Test
    fun `the avatar follows the bubble as it grows`() {
        composeRule.setContent { PingogramTheme(dynamicColor = false) { SharedTransitionLayout { MessageRow() } } }

        bubbleHeight = 150

        assertAvatarAtBubbleBottom()
    }

    @Test
    fun `the avatar follows the bubble as it grows by what the label below it loses`() {
        composeRule.setContent { PingogramTheme(dynamicColor = false) { SharedTransitionLayout { MessageRow() } } }

        bubbleHeight = 148
        labelHeight = 32

        assertAvatarAtBubbleBottom()
    }

    private fun assertAvatarAtBubbleBottom() =
        assertEquals(
            NAME_HEIGHT.dp + bubbleHeight.dp,
            composeRule.onNodeWithTag(AVATAR).getBoundsInRoot().bottom,
        )

    @Composable
    private fun MessageRow() =
        WithAvatarColumn(
            isOutgoing = false,
            modifier =
                Modifier.layout { measurable, constraints ->
                    measures++
                    val row = measurable.measure(constraints)
                    layout(row.width, row.height) { row.place(0, 0) }
                },
            avatarColumn = { Box(Modifier.size(32.dp).testTag(AVATAR)) },
        ) {
            WithNameAbove(Modifier, name = { Spacer(Modifier.height(NAME_HEIGHT.dp)) }) {
                WithFooter(
                    isOutgoing = false,
                    modifier = Modifier,
                    bubble = { Spacer(Modifier.height(bubbleHeight.dp)) },
                    footer = { Spacer(Modifier.height(labelHeight.dp)) },
                )
            }
        }

    private companion object {
        const val NAME_HEIGHT = 20
        const val AVATAR = "avatar"
    }
}
