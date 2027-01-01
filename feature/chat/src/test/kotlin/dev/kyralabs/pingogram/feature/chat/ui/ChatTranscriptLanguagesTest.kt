package dev.kyralabs.pingogram.feature.chat.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Transcript
import dev.kyralabs.pingogram.core.domain.model.TranscriptionLanguages
import dev.kyralabs.pingogram.core.domain.model.TranscriptionResult
import dev.kyralabs.pingogram.core.domain.model.TranscriptionSettings
import dev.kyralabs.pingogram.core.domain.model.VoiceNote
import dev.kyralabs.pingogram.core.domain.model.Waveform
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.transcription.BubbleTranscript
import dev.kyralabs.pingogram.feature.chat.ui.transcription.TranscriptLanguages
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The speech language of a chat's transcripts in [ChatViewModel] (`ChatTranscripts`): offered where two or more are
 * ready, a text made again in the one chosen, and the chat's memory of it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatTranscriptLanguagesTest : ChatViewModelHarness() {
    private val ready = persistentListOf(ENGLISH, HINDI)

    /**
     * A conversation in front with voice messages 1 and 2, whose text [kept] holds, those [visible] on screen; English
     * and Hindi are ready.
     */
    private fun TestScope.conversation(
        kept: Map<Long, Transcript> = emptyMap(),
        visible: Set<Long> = setOf(1, 2),
    ): ChatViewModel {
        transcriber.languages = TranscriptionLanguages(ready = ready)
        transcripts.saved.value = mapOf(PRIVATE_CHAT to kept)
        listOf(1, 2).forEach { files.setFile(FILE_BASE + it, FileState.Downloaded("/files/voice$it.ogg", size = 1)) }
        chats.setChats(chat())
        messages.setHistory(PRIVATE_CHAT, history(voice(1), voice(2)))
        return viewModel(PRIVATE_CHAT, savedState)
            .also { send(it, ChatEvent.Started, ChatEvent.MessagesVisible(visible)) }
    }

    private fun voice(id: Int) =
        message(
            id.toLong(),
            content =
                MessageContent.VoiceNote(
                    VoiceNote(12, waveform = Waveform(ByteArray(0)), file = FileRef(FILE_BASE + id, size = 1)),
                    caption = ChatFixtures.text(""),
                    isListened = true,
                ),
        )

    private fun ChatViewModel.shown(id: Long) = bubble(id).transcript as BubbleTranscript.Shown

    @Test
    fun `another language makes the text again in it and replaces the old one`() =
        runViewModelTest {
            val viewModel = conversation()
            send(viewModel, TranscriptionEvent.Transcribe(1))
            assertEquals(TranscriptLanguages(ENGLISH, ready), viewModel.shown(1).languages)

            val gate = CompletableDeferred<Unit>()
            transcriber.gate = gate
            transcriber.result = TranscriptionResult.Recognized(NAMASTE, HINDI)
            send(viewModel, TranscriptionEvent.ChooseLanguage(1, HINDI))
            assertEquals(TEXT, viewModel.shown(1).text)
            assertEquals(TranscriptLanguages(ENGLISH, ready, working = HINDI), viewModel.shown(1).languages)

            gate.complete(Unit)
            runCurrent()
            assertEquals(
                BubbleTranscript.Shown(NAMASTE, showsNotice = true, languages = TranscriptLanguages(HINDI, ready)),
                viewModel.bubble(1).transcript,
            )
            assertEquals(listOf(null, HINDI), transcriber.askedIn)
        }

    @Test
    fun `the chat's next texts are made in the language chosen, its other ones stay`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(2L to english(TEXT)))
            transcriber.result = TranscriptionResult.Recognized(NAMASTE, HINDI)
            send(viewModel, TranscriptionEvent.Transcribe(2), TranscriptionEvent.ChooseLanguage(2, HINDI))

            send(viewModel, TranscriptionEvent.Transcribe(1))
            assertEquals(listOf<String?>(HINDI, HINDI), transcriber.askedIn)

            transcriber.result = TranscriptionResult.Recognized(TEXT, ENGLISH)
            send(viewModel, TranscriptionEvent.ChooseLanguage(1, ENGLISH))
            assertEquals(HINDI, viewModel.shown(2).languages?.made)
            assertEquals(ENGLISH, transcripts.languages.value[PRIVATE_CHAT])
        }

    @Test
    fun `automatic transcription uses the chat's language`() =
        runViewModelTest {
            transcriptionSettings.settings.value = TranscriptionSettings(automatic = true)
            transcripts.languages.value = mapOf(PRIVATE_CHAT to HINDI)

            conversation(visible = setOf(1))

            assertEquals(listOf<String?>(HINDI), transcriber.askedIn)
        }

    @Test
    fun `a chat whose language is gone still gets its text, in the one the recognizer takes instead`() =
        runViewModelTest {
            transcripts.languages.value = mapOf(PRIVATE_CHAT to "ta-IN")
            val viewModel = conversation()

            send(viewModel, TranscriptionEvent.Transcribe(1))

            assertEquals(listOf<String?>("ta-IN"), transcriber.askedIn)
            assertEquals(TranscriptLanguages(ENGLISH, ready), viewModel.shown(1).languages)
        }

    @Test
    fun `where another language fails the old text stays and says so, until it is tried again`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to english(TEXT)))
            transcriber.result = TranscriptionResult.Failed
            send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.ChooseLanguage(1, HINDI))

            assertEquals(TEXT, viewModel.shown(1).text)
            assertEquals(TranscriptLanguages(ENGLISH, ready, failed = HINDI), viewModel.shown(1).languages)

            transcriber.result = TranscriptionResult.Recognized(NAMASTE, HINDI)
            send(viewModel, TranscriptionEvent.ChooseLanguage(1, HINDI))
            assertEquals(NAMASTE, viewModel.shown(1).text)
            assertEquals(TranscriptLanguages(HINDI, ready), viewModel.shown(1).languages)
        }

    @Test
    fun `a text that came in another language than the one chosen does not replace the old one`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to english(TEXT)))
            transcriber.result = TranscriptionResult.Recognized("something else", ENGLISH)

            send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.ChooseLanguage(1, HINDI))

            assertEquals(TEXT, viewModel.shown(1).text)
            assertEquals(HINDI, viewModel.shown(1).languages?.failed)
        }

    @Test
    fun `a language chosen while a first text is still being saved leaves no message loading`() =
        runViewModelTest {
            val viewModel = conversation()
            transcriptionSettings.gate = CompletableDeferred()
            send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.Transcribe(2))
            assertEquals(BubbleTranscript.Transcribing, viewModel.bubble(1).transcript)
            assertEquals(BubbleTranscript.Transcribing, viewModel.bubble(2).transcript)

            send(viewModel, TranscriptionEvent.ChooseLanguage(1, ENGLISH))
            assertEquals(TEXT, viewModel.shown(1).text)

            transcriber.gate = CompletableDeferred()
            send(viewModel, TranscriptionEvent.ChooseLanguage(2, HINDI))
            assertEquals(TEXT, viewModel.shown(2).text)
            assertEquals(HINDI, viewModel.shown(2).languages?.working)
        }

    @Test
    fun `a second try that hears no words leaves a text with words as it was`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to english(TEXT)))
            transcriber.result = TranscriptionResult.Recognized("", HINDI)

            send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.ChooseLanguage(1, HINDI))

            assertEquals(TEXT, viewModel.shown(1).text)
            assertEquals(TranscriptLanguages(ENGLISH, ready, failed = HINDI), viewModel.shown(1).languages)
        }

    @Test
    fun `a second try that hears no words either replaces a text without words`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to english("")))
            transcriber.result = TranscriptionResult.Recognized("", HINDI)

            send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.ChooseLanguage(1, HINDI))

            assertEquals("", viewModel.shown(1).text)
            assertEquals(TranscriptLanguages(HINDI, ready), viewModel.shown(1).languages)
        }

    @Test
    fun `the language a text is in already is kept for the chat without making it again`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to english(TEXT)))

            send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.ChooseLanguage(1, ENGLISH))

            assertEquals(emptyList<String>(), transcriber.transcribed)
            assertEquals(ENGLISH, transcripts.languages.value[PRIVATE_CHAT])
        }

    @Test
    fun `a text from before its language was kept offers the languages and guesses none`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to Transcript(TEXT)))

            send(viewModel, TranscriptionEvent.Transcribe(1))

            assertEquals(TranscriptLanguages(made = null, ready = ready), viewModel.shown(1).languages)
        }

    @Test
    fun `with one language ready there is nothing to choose`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to english(TEXT)))
            transcriber.languages = TranscriptionLanguages(ready = persistentListOf(ENGLISH))

            send(viewModel, TranscriptionEvent.Transcribe(1))

            assertNull(viewModel.shown(1).languages)
        }

    @Test
    fun `the languages are asked for once each time the chat comes to the front, from the first text on`() =
        runViewModelTest {
            val viewModel = conversation()
            assertEquals(0, transcriber.languagesAsked)

            send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.Transcribe(2))
            assertEquals(1, transcriber.languagesAsked)

            send(viewModel, ChatEvent.Stopped, ChatEvent.Started)
            assertEquals(2, transcriber.languagesAsked)
        }

    @Test
    fun `a text that is not on screen asks for no languages, scrolling to it asks once`() =
        runViewModelTest {
            val automatic = Transcript(TEXT, isAutomatic = true, language = ENGLISH)
            val viewModel = conversation(kept = mapOf(1L to automatic), visible = setOf(2))
            assertEquals(0, transcriber.languagesAsked)

            send(viewModel, ChatEvent.MessagesVisible(setOf(1, 2)))
            assertEquals(1, transcriber.languagesAsked)
            assertEquals(TranscriptLanguages(ENGLISH, ready), viewModel.shown(1).languages)

            send(viewModel, ChatEvent.MessagesVisible(setOf(2)), ChatEvent.MessagesVisible(setOf(1)))
            assertEquals(1, transcriber.languagesAsked)
        }

    @Test
    fun `without the microphone permission the text is made again once it is granted`() =
        runViewModelTest {
            val viewModel = conversation(kept = mapOf(1L to english(TEXT)))
            transcriber.result = TranscriptionResult.NeedsMicrophonePermission

            viewModel.effects.test {
                send(viewModel, TranscriptionEvent.Transcribe(1), TranscriptionEvent.ChooseLanguage(1, HINDI))
                assertEquals(TranscriptionEffect.ExplainMicrophone, awaitItem())
            }
            assertEquals(TranscriptLanguages(ENGLISH, ready), viewModel.shown(1).languages)

            transcriber.result = TranscriptionResult.Recognized(NAMASTE, HINDI)
            send(viewModel, TranscriptionEvent.PermissionAnswered(granted = true))
            assertEquals(NAMASTE, viewModel.shown(1).text)
        }

    private fun english(text: String) = Transcript(text, language = ENGLISH)

    private companion object {
        const val TEXT = "Hello from the voice message"
        const val NAMASTE = "नमस्ते"
        const val ENGLISH = "en-US"
        const val HINDI = "hi-IN"
        const val FILE_BASE = 500
    }
}
