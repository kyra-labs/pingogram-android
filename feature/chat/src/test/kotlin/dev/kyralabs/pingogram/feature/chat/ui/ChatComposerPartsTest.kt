package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerMode
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import dev.kyralabs.pingogram.feature.chat.ui.videonote.VideoNoteRecording
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [ChatComposerParts] on the harness's fakes: the composer's parts made over the shared [ChatPartContext]. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatComposerPartsTest : ChatViewModelHarness() {
    private val effects = mutableListOf<ChatEffect>()
    private val onScreen = MutableStateFlow(false)

    private fun TestScope.composerParts(): ChatComposerParts =
        ChatComposerParts(
            parts =
                ChatPartContext(
                    chatId = PRIVATE_CHAT,
                    savedState = savedState,
                    scope = backgroundScope,
                    onEffect = { effects += it },
                    history = MutableSharedFlow<ChatHistory>(replay = 1),
                    messageOf = { null },
                ),
            repositories = ConversationRepositories(users, chats, search, groups, messages, attachments),
            sources =
                ComposerSources(
                    actions = messageActions,
                    recording =
                        ComposerRecording(
                            voice = recorder,
                            voiceNotes = voiceNotes,
                            video = VideoNoteRecording(camera, videoNotes, composerSettings),
                            videoNotes = videoNotes,
                            clock = { testScheduler.currentTime },
                        ),
                    sendAs = sendAs,
                    shareInbox = shareInbox,
                    polls = polls,
                    targetPreferences = TargetPreferences(),
                ),
            conversation =
                ComposerConversation(
                    drafts = flowOf(null),
                    onScreen = onScreen,
                    originalByDefault = flowOf(false),
                    now = { clock.now().epochSecond },
                    onRecordStart = {},
                ),
            dispatcher = StandardTestDispatcher(testScheduler),
            log = { logged += it },
        ).also { runCurrent() }

    @Test
    fun `a shared text waits for the conversation's screen and draft, then fills its composer, unsent`() =
        runTest {
            val parts = composerParts()
            parts.composer.start()
            parts.shares.start()
            shareInbox.deliver(PRIVATE_CHAT, SharedContent(FormattedText("Look", persistentListOf())))
            runCurrent()
            assertEquals("", parts.composer.text.content.text)

            onScreen.value = true
            runCurrent()

            assertEquals("Look", parts.composer.text.content.text)
            assertTrue(messages.sent.isEmpty())
        }

    @Test
    fun `a voice message to record goes where the conversation's effects go`() =
        runTest {
            composerParts().shares.start()
            onScreen.value = true

            shareInbox.deliver(PRIVATE_CHAT, SharedContent(voiceNote = true))
            runCurrent()

            assertEquals(listOf(ChatEffect.RecordVoiceNow), effects)
        }

    @Test
    fun `a reply to a message that turns out gone ends, through the composer's targets`() =
        runTest {
            val parts = composerParts()
            parts.composer.reply(GONE)

            parts.targets.require(GONE, history())
            runCurrent()

            assertEquals(ComposerMode.Writing, parts.composer.mode.value)
            assertEquals(null, parts.targets[GONE])
        }

    private companion object {
        const val GONE = 42L
    }
}
