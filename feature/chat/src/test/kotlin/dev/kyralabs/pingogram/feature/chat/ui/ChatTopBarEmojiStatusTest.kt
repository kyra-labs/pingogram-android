package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.testing.AnimatedEmojiStatuses
import dev.kyralabs.pingogram.core.testing.AnimatedEmojiStatuses.Companion.TURN_MILLIS
import dev.kyralabs.pingogram.core.testing.AnimatedEmojiStatuses.Companion.TWO_TURNS
import dev.kyralabs.pingogram.core.testing.windowFrames
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The other user's animated emoji status in the conversation's top bar plays twice, then the conversation at rest draws
 * no more frames (`docs/PERFORMANCE.md` §4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatTopBarEmojiStatusTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the status plays twice, then the conversation draws no more frames`() {
        val statuses = AnimatedEmojiStatuses(count = 1, now = { composeRule.mainClock.currentTime })
        val chat = ChatPreviewData.privateChat
        val state = chat.copy(header = chat.header?.copy(emojiStatusId = 1))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalCustomEmoji provides statuses.renderer) {
                    ChatScreen(state = state, onEvent = {}, onBack = {})
                }
            }
        }

        composeRule.windowFrames(3 * TURN_MILLIS)

        assertEquals(listOf(0) + TWO_TURNS, statuses.frames(1))
        assertEquals(0, composeRule.windowFrames(3 * TURN_MILLIS))
        assertEquals(listOf(0) + TWO_TURNS, statuses.frames(1))
    }
}
