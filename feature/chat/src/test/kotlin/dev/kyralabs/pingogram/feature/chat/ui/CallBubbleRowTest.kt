package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.component.CallStarter
import dev.kyralabs.pingogram.core.ui.component.LocalCallStarter
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.CallPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A call's bubble (`docs/DESIGN_SYSTEM.md` §6 "Call bubbles"): one accessible button with the call's words that calls
 * back the way the call went, voice or video, and only text without a way to call.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class CallBubbleRowTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    private val starter =
        object : CallStarter {
            override fun call(userId: Long) {
                calls += "voice $userId"
            }

            override fun videoCall(userId: Long) {
                calls += "video $userId"
            }

            override fun canVideoCall(userId: Long): Flow<Boolean> = flowOf(true)
        }

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun setScreen(starter: CallStarter? = this.starter) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalCallStarter provides starter) {
                    ChatScreen(state = CallPreviewData.calls, onEvent = {}, onBack = {})
                }
            }
        }
    }

    @Test
    fun `tapping a voice call's bubble calls back with voice`() {
        setScreen()

        composeRule
            .onNodeWithContentDescription("Outgoing call, 1:05, 9:30 AM")
            .assertHasClickAction()
            .assert(
                SemanticsMatcher("labelled Call back") { node ->
                    node.config.getOrNull(SemanticsActions.OnClick)?.label == string(R.string.chat_call_back)
                },
            ).performClick()

        assertEquals(listOf("voice ${ChatPreviewData.ADA}"), calls)
    }

    @Test
    fun `tapping a video call's bubble calls back with the camera`() {
        setScreen()

        composeRule.onNodeWithContentDescription("Incoming video call, 24:37, 11:02 AM").performClick()

        assertEquals(listOf("video ${ChatPreviewData.ADA}"), calls)
    }

    @Test
    fun `call bubbles pass the accessibility audit`() {
        setScreen()

        composeRule.onNodeWithContentDescription("Missed call, 6:05 PM").assertHasClickAction()
        composeRule.assertAccessible()
    }

    @Test
    fun `without a way to call the bubble is not a button`() {
        setScreen(starter = null)

        composeRule.onNodeWithContentDescription("Outgoing call, 1:05, 9:30 AM").assertHasNoClickAction()
    }
}
