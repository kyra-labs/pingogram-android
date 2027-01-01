package dev.kyralabs.pingogram.feature.chat.ui.panel

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.preview.PanelPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The emoji panel's keys vibrate as a keyboard's do. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class EmojiPanelHapticsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `each tap on backspace vibrates as a key`() {
        val haptics = RecordingHaptics()
        var deleted = 0
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(*haptics.provided()) {
                    EmojiPanel(
                        state = PanelPreviewData.content,
                        onEmoji = {},
                        onBackspace = { deleted++ },
                        onSticker = {},
                        onEvent = {},
                        modifier = Modifier.fillMaxWidth().height(PANEL_HEIGHT),
                    )
                }
            }
        }

        val backspace = RuntimeEnvironment.getApplication().getString(R.string.panel_backspace)
        repeat(2) { composeRule.onNodeWithContentDescription(backspace).performClick() }

        assertEquals(2, deleted)
        assertEquals(List(2) { HapticFeedbackType.KeyboardTap }, haptics.played)
    }

    private companion object {
        val PANEL_HEIGHT = 320.dp
    }
}
