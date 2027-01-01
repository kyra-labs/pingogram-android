package dev.kyralabs.pingogram.core.ui.component

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** "Delete chat?": its check box, with a haptic that reaches the dialog's own window, and what it confirms. */
@RunWith(RobolectricTestRunner::class)
class DeleteChatDialogTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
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

    @Test
    fun `the check box vibrates as it goes on and off, and the dialog confirms it`() {
        val haptics = RecordingHaptics()
        val confirmed = mutableListOf<Boolean>()
        val dialog = DeleteDialog.Single(4, UiText.Plain("Grace"), DeleteKind.DeleteChat, DeleteForEveryone.OtherUser)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    DeleteChatDialog(dialog, onConfirm = { confirmed += it }, onDismiss = {})
                }
            }
        }

        repeat(TAPS) { composeRule.onNode(isToggleable()).performClick() }
        composeRule.onNodeWithText("Delete").performClick()

        val on = HapticFeedbackType.ToggleOn
        assertEquals(listOf(on, HapticFeedbackType.ToggleOff, on), haptics.played)
        assertEquals(listOf(true), confirmed)
    }

    private companion object {
        /** On, off and on again. */
        const val TAPS = 3
    }
}
