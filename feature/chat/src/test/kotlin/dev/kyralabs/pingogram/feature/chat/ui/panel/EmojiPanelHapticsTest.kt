package dev.kyralabs.pingogram.feature.chat.ui.panel

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.preview.PanelPreviewData
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The emoji panel's keys vibrate as a keyboard's do, and its tabs tick. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class EmojiPanelHapticsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val haptics = RecordingHaptics()
    private var deleted = 0

    @Before
    fun setPanel() =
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

    @Test
    fun `each tap on backspace vibrates as a key`() {
        repeat(2) { tap(R.string.panel_backspace) }

        assertEquals(2, deleted)
        assertEquals(List(2) { HapticFeedbackType.KeyboardTap }, haptics.played)
    }

    @Test
    fun `a tap on another tab ticks, on the tab that shows it does not`() {
        tap(R.string.panel_tab_emoji)
        assertEquals(emptyList<Any>(), haptics.played)

        tap(R.string.panel_tab_stickers)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
    }

    private fun tap(
        @StringRes description: Int,
    ) {
        val label = RuntimeEnvironment.getApplication().getString(description)
        composeRule.onNodeWithContentDescription(label).performTouchInput { click() }
        composeRule.waitForIdle()
    }

    private companion object {
        val PANEL_HEIGHT = 320.dp
    }
}
