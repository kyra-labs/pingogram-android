package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardContent
import dev.kyralabs.pingogram.feature.chat.ui.preview.ForwardPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The forward sheet's chats vibrate as a tap picks them or drops them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ForwardTargetHapticsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a tap on a chat vibrates as it is picked or dropped`() {
        val haptics = RecordingHaptics()
        val sheet = ForwardPreviewData.sheet.copy(selectedIds = ForwardPreviewData.withSelection.selectedIds)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    Column {
                        ForwardContent(
                            sheet = sheet,
                            query = remember { TextFieldState() },
                            comment = remember { ComposerText() },
                            onEvent = {},
                            onSend = {},
                            onLink = {},
                        )
                    }
                }
            }
        }

        composeRule.onAllNodes(isOn()).onFirst().performClick()
        composeRule.onAllNodes(isOff()).onFirst().performClick()

        assertEquals(listOf(HapticFeedbackType.ToggleOff, HapticFeedbackType.ToggleOn), haptics.played)
    }
}
