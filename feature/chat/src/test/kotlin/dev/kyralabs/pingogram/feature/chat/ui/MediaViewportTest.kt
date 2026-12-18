package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.LocalVoiceChats
import dev.kyralabs.pingogram.core.ui.component.VoiceChatSummary
import dev.kyralabs.pingogram.core.ui.component.VoiceChats
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalSharedMediaShapes
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.ProvideSharedTransitionScope
import dev.kyralabs.pingogram.core.ui.transition.SharedMediaShapes
import dev.kyralabs.pingogram.feature.chat.ui.actionbar.LocalChatActionBar
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.PinnedPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ScheduledPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.TranslationPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackUi
import dev.kyralabs.pingogram.feature.chat.ui.welcome.welcomePackPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A photo, video or GIF on its way between its bubble and the media viewer is clipped, at the bubble, to where the
 * conversation shows its messages: below every bar that floats over their top, so it ends its way back under them, not
 * over them, and the clip follows a bar growing in or shrinking away.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MediaViewportTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(ChatPreviewData.groupChat)
    private var welcome by mutableStateOf<WelcomePackUi?>(null)
    private var actionBar by mutableStateOf(false)
    private val voiceChat = MutableStateFlow<VoiceChatSummary?>(null)
    private lateinit var shapes: SharedMediaShapes

    @Test
    fun `the clip leaves out the action bar`() = assertLeftOut { actionBar = true }

    @Test
    fun `the clip leaves out the voice chat bar`() =
        assertLeftOut { voiceChat.value = VoiceChatSummary(participantCount = 3, isLiveStream = false, false) }

    @Test
    fun `the clip leaves out the pinned messages bar`() =
        assertLeftOut { state = state.copy(pinnedBar = PinnedPreviewData.many) }

    @Test
    fun `the clip leaves out the translate bar`() =
        assertLeftOut { state = state.copy(translateBar = TranslationPreviewData.barOff) }

    @Test
    fun `the clip leaves out the scheduled messages bar`() =
        assertLeftOut { state = state.copy(scheduledBar = ScheduledPreviewData.bar) }

    @Test
    fun `the clip leaves out the welcome pack`() = assertLeftOut { welcome = welcomePackPreview.copy(collapsed = true) }

    @Test
    fun `the clip leaves out the whole stack of bars, and rises back as they go`() {
        setScreen()
        val withoutBars = clipTop()

        state = state.copy(pinnedBar = PinnedPreviewData.many, translateBar = TranslationPreviewData.barOff)
        actionBar = true
        composeRule.waitForIdle()
        val stack = stackBottom()
        val withStack = clipTop()

        state = state.copy(pinnedBar = null, translateBar = null)
        actionBar = false
        composeRule.waitForIdle()

        assertEquals("The clip starts where the stack ends", stack, withStack, HALF_PIXEL)
        assertEquals("Without the bars the clip is back where it was", withoutBars, clipTop(), HALF_PIXEL)
    }

    /** Shows the conversation with no bar, then the bar that [show] shows, and asserts the clip starts below it. */
    private fun assertLeftOut(show: () -> Unit) {
        setScreen()
        val withoutBar = clipTop()

        show()
        composeRule.waitForIdle()
        val bar = stackBottom()
        val withBar = clipTop()

        assertTrue("The bar shows below the clip's top without it, $withoutBar, at $bar", bar > withoutBar)
        assertEquals("The clip starts where the bar ends", bar, withBar, HALF_PIXEL)
    }

    /** The top of the clip, at its bubble, of media that covers the whole window. */
    private fun clipTop(): Float {
        val window = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        return checkNotNull(shapes.clipAtBubble(window)) { "The media shows in the conversation" }.top
    }

    /** The bottom of the stack of the top bars, in the window. */
    private fun stackBottom(): Float =
        composeRule
            .onNodeWithTag(TOP_BARS_TEST_TAG)
            .fetchSemanticsNode()
            .boundsInRoot.bottom

    @OptIn(ExperimentalSharedTransitionApi::class)
    private fun setScreen() {
        val voiceChats = FakeVoiceChats(voiceChat)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalVoiceChats provides voiceChats,
                    LocalChatActionBar provides { padding -> if (actionBar) ActionBar(padding) },
                ) {
                    SharedTransitionLayout {
                        ProvideSharedTransitionScope(this) {
                            shapes = checkNotNull(LocalSharedMediaShapes.current)
                            AnimatedVisibility(visible = true, label = "conversation") {
                                ProvideNavAnimatedVisibilityScope(this) {
                                    ChatScreen(
                                        state = state,
                                        onEvent = {},
                                        onBack = {},
                                        onOpenScheduledMessages = {},
                                        welcome = welcome,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private class FakeVoiceChats(
        private val summary: Flow<VoiceChatSummary?>,
    ) : VoiceChats {
        override fun voiceChat(chatId: Long): Flow<VoiceChatSummary?> = summary

        override fun join(chatId: Long) = Unit

        override fun start(chatId: Long) = Unit

        override fun joinConference(link: String) = Unit

        override fun joinInvitation(
            chatId: Long,
            messageId: Long,
        ) = Unit

        override fun watchLiveStory(
            chatId: Long,
            groupCallId: Int,
        ) = Unit
    }

    private companion object {
        const val HALF_PIXEL = 0.5f
    }
}

/** A stand-in for the route's action bar card, inset from the top as the cards are. */
@Composable
private fun ActionBar(padding: PaddingValues) {
    Box(
        Modifier
            .padding(top = padding.calculateTopPadding())
            .fillMaxWidth()
            .height(48.dp),
    )
}
