package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The player pill's slot in a conversation: it shows what plays from another chat, and from this one while its
 * message is off the screen; its two lines open the chat at the message.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class NowPlayingSlotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val playing = MutableStateFlow<NowPlayingState?>(null)
    private val visible = MutableStateFlow<Set<Long>>(emptySet())
    private val events = mutableListOf<NowPlayingEvent>()
    private val opened = mutableListOf<Pair<Long, Long>>()

    private fun playing(chatId: Long) {
        playing.value = NowPlayingState(chatId, MESSAGE, NowPlayingSamples.voice, progress = { 0f })
    }

    private fun showConversation() {
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                val slot =
                    rememberNowPlayingSlot(playing, CHAT, visible, events::add) { chat, id ->
                        opened +=
                            chat to id
                    }
                slot(PaddingValues())
            }
        }
        composeRule.waitForIdle()
    }

    private fun pillCount() = composeRule.onAllNodes(hasText(TITLE)).fetchSemanticsNodes().size

    @Test
    fun `nothing plays, no pill`() {
        showConversation()

        assertEquals(0, pillCount())
    }

    @Test
    fun `another chat's voice message shows, and its lines open that chat at it`() {
        playing(OTHER_CHAT)
        showConversation()

        composeRule.onNodeWithText(TITLE).assertIsDisplayed().performClick()

        assertEquals(listOf(OTHER_CHAT to MESSAGE), opened)
        assertEquals(listOf(NowPlayingEvent.Open), events)
    }

    @Test
    fun `this chat's voice message gives way to its bubble while that shows`() {
        playing(CHAT)
        visible.value = setOf(MESSAGE)
        showConversation()
        assertEquals(0, pillCount())

        visible.value = setOf(MESSAGE + 1)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(TITLE).assertIsDisplayed()
    }

    private companion object {
        const val CHAT = 10L
        const val OTHER_CHAT = 20L
        const val MESSAGE = 5L
        const val TITLE = "Ada Lovelace"
    }
}
