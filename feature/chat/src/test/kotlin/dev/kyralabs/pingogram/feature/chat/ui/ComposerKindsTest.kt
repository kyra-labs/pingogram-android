package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What takes the composer's place (Join, Start, a reason it cannot be used, nothing) and the composer replace one
 * another with a crossfade as the bar's height, and so the messages' inset, changes (`docs/DESIGN_SYSTEM.md` §5); a
 * chat still opens on its composer at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ComposerKindsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(ChatPreviewData.privateChat)

    @Test
    fun `joining crossfades the join button into the composer`() {
        state = ChatPreviewData.privateChat.copy(composer = JOIN)
        composeRule.setContent { PingogramTheme { ChatScreen(state = state, {}, {}) } }
        composeRule.waitForIdle()
        val joinButton = composeRule.activity.getString(R.string.composer_join_group)

        composeRule.mainClock.autoAdvance = false
        state = ChatPreviewData.privateChat
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(PART_OF_A_CROSSFADE_MILLIS)
        composeRule.onNodeWithText(joinButton).assertExists()
        composeRule.onNode(hasSetTextAction()).assertExists()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText(joinButton).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).assertExists()
    }

    @Test
    fun `when the composer goes, the bar shrinks away and the messages move down into its room`() {
        composeRule.setContent { PingogramTheme { ChatScreen(state = state, {}, {}) } }
        composeRule.waitForIdle()
        val overComposer = newestBottom()

        composeRule.mainClock.autoAdvance = false
        state = ChatPreviewData.privateChat.copy(composer = ComposerUiState.Hidden)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(PART_OF_A_CROSSFADE_MILLIS)
        val moving = newestBottom()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val withoutComposer = newestBottom()

        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        assertTrue("$overComposer < $moving < $withoutComposer", moving > overComposer && moving < withoutComposer)
    }

    @Test
    fun `a chat opens on its composer at once, without it growing in`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { PingogramTheme { ChatScreen(state = state, {}, {}) } }
        // The first frame without the composer, then the one that brings it in.
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.onNode(hasSetTextAction()).assertExists()
        val opened = newestBottom()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(newestBottom(), opened)
    }

    private fun newestBottom(): Dp = composeRule.onNodeWithContentDescription(NEWEST).getBoundsInRoot().bottom

    private companion object {
        val JOIN = ComposerUiState.Join(isChannel = false, requestsToJoin = false)

        /** The newest message of [ChatPreviewData.privateChat], as screen readers hear it. */
        const val NEWEST = "Ada, 9:46 AM: See you there!"

        /** Into the crossfade and the bar's growth on the default spatial spring, well before they settle. */
        const val PART_OF_A_CROSSFADE_MILLIS = 100L
    }
}
