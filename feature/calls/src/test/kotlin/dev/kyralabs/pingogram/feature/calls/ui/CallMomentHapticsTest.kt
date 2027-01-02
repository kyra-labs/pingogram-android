package dev.kyralabs.pingogram.feature.calls.ui

import android.content.ComponentName
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.calls.CallMoment
import dev.kyralabs.pingogram.feature.calls.R
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** What a call feels like (`docs/DESIGN_SYSTEM.md` §5): its moments ([CallMomentHaptics]) and the user's own end. */
@RunWith(RobolectricTestRunner::class)
class CallMomentHapticsTest {
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val haptics = RecordingHaptics()
    private val moments = MutableSharedFlow<CallMoment>(extraBufferCapacity = 1)
    private val events = mutableListOf<GroupCallEvent>()

    @Test
    fun `connected is a Confirm, ended a Reject`() {
        setMoments()

        send(CallMoment.Connected)
        send(CallMoment.Ended)

        assertEquals(listOf(HapticFeedbackType.Confirm, HapticFeedbackType.Reject), haptics.played)
    }

    @Test
    fun `nothing at the ear, where the display is off`() {
        setMoments()
        val display = shadowOf(composeRule.activity.window.decorView.display)

        display.setState(Display.STATE_OFF)
        send(CallMoment.Connected)
        assertEquals(emptyList<Any>(), haptics.played)

        display.setState(Display.STATE_ON)
        send(CallMoment.Ended)
        assertEquals(listOf(HapticFeedbackType.Reject), haptics.played)
    }

    @Test
    fun `nothing while the call's screen does not show`() {
        setMoments()

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        moments.tryEmit(CallMoment.Connected)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()

        assertEquals(emptyList<Any>(), haptics.played)
    }

    @Test
    fun `leaving a voice chat is a Confirm, opening its menu is nothing`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    LeaveButton(canEnd = true, isStream = false, onEvent = { events += it })
                }
            }
        }

        click(hasContentDescription(string(R.string.group_call_leave)))
        click(hasText(string(R.string.group_call_end)))
        assertEquals(emptyList<Any>(), haptics.played)

        click(hasText(string(R.string.group_call_end_confirm)))
        assertEquals(listOf(GroupCallEvent.EndForEveryone), events)
        assertEquals(listOf(HapticFeedbackType.Confirm), haptics.played)
    }

    private fun click(matcher: SemanticsMatcher) {
        composeRule.onNode(matcher and hasClickAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun setMoments() {
        composeRule.setContent { CompositionLocalProvider(*haptics.provided()) { CallMomentHaptics(moments) } }
        composeRule.waitForIdle()
    }

    private fun send(moment: CallMoment) {
        moments.tryEmit(moment)
        composeRule.waitForIdle()
    }

    private fun string(id: Int): String = composeRule.activity.getString(id)
}
