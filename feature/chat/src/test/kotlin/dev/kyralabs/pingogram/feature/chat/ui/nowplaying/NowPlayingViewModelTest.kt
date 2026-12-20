package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSpeed
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModel
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModelHarness
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The player pill's [NowPlayingViewModel]: what the app's one player plays, whichever chat started it, and the pill's
 * buttons going through the same commands as the media notification.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingViewModelTest : ChatViewModelHarness() {
    private fun voice(fileId: Int) =
        ContentPreviewData.voiceNote(isListened = true).let { content ->
            content.copy(voiceNote = content.voiceNote.copy(file = FileRef(fileId, size = 4)))
        }

    private val song = ContentPreviewData.audio

    /** A chat with voice messages 1 and 2 and a song 3, all downloaded, and the pill's view model watching. */
    private fun TestScope.playing(messageId: Long): Pair<ChatViewModel, NowPlayingViewModel> {
        listOf(VOICE_1, VOICE_2, song.audio.file.id).forEach {
            files.setFile(it, FileState.Downloaded(path = "/f$it", size = 4))
        }
        val chat =
            showing(
                chat(),
                history(
                    message(1, content = voice(VOICE_1)),
                    message(2, content = voice(VOICE_2)),
                    message(3, content = song),
                ),
            )
        val pill = NowPlayingViewModel(chatPlayback)
        backgroundScope.launch { pill.state.collect {} }
        send(chat, ChatEvent.PlayPause(messageId, fileId = 0))
        return chat to pill
    }

    private val NowPlayingViewModel.pill get() = state.value!!.pill

    private fun TestScope.press(
        viewModel: NowPlayingViewModel,
        event: NowPlayingEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    @Test
    fun `nothing plays, no pill`() =
        runViewModelTest {
            val pill = NowPlayingViewModel(chatPlayback)
            backgroundScope.launch { pill.state.collect {} }
            runCurrent()

            assertNull(pill.state.value)
        }

    @Test
    fun `nothing in the player since the start, no pill to compose`() =
        runViewModelTest {
            runCurrent()

            assertFalse(chatPlayback.hasPlayed)
        }

    @Test
    fun `once something was in the player, the pill stays composed after it stops`() =
        runViewModelTest {
            val (_, viewModel) = playing(1)
            assertTrue(chatPlayback.hasPlayed)

            press(viewModel, NowPlayingEvent.Stop)

            assertNull(viewModel.state.value)
            assertTrue(chatPlayback.hasPlayed)
        }

    @Test
    fun `a voice message shows who sent it, where, its speed and the next one`() =
        runViewModelTest {
            playbackSettings.playbackSpeed.value = PlaybackSpeed.Faster

            val (_, viewModel) = playing(1)

            val state = viewModel.state.value!!
            assertEquals(ChatFixtures.PRIVATE_CHAT to 1L, state.chatId to state.messageId)
            assertEquals(
                NowPlayingPill(
                    title = UiText.Plain("User ${ChatFixtures.ADA}"),
                    subtitle = UiText.Plain("Chat ${ChatFixtures.PRIVATE_CHAT}"),
                    isPlaying = true,
                    hasPrevious = false,
                    hasNext = true,
                    speed = PlaybackSpeed.Faster,
                ),
                state.pill,
            )
        }

    @Test
    fun `a song shows its title and performer, with no speed`() =
        runViewModelTest {
            val (_, viewModel) = playing(3)

            assertEquals(UiText.Plain(song.audio.title), viewModel.pill.title)
            assertEquals(UiText.Plain(song.audio.performer), viewModel.pill.subtitle)
            assertNull(viewModel.pill.speed)
        }

    @Test
    fun `play and pause, next and previous, speed and stop go to the player`() =
        runViewModelTest {
            val (chat, viewModel) = playing(1)

            press(viewModel, NowPlayingEvent.PlayPause)
            assertFalse(viewModel.pill.isPlaying)
            press(viewModel, NowPlayingEvent.PlayPause)
            assertTrue(viewModel.pill.isPlaying)
            press(viewModel, NowPlayingEvent.ChangeSpeed)
            assertEquals(PlaybackSpeed.Faster, viewModel.pill.speed)
            press(viewModel, NowPlayingEvent.Next)
            assertEquals(2L, viewModel.state.value!!.messageId)
            press(viewModel, NowPlayingEvent.Previous)
            assertEquals(1L, viewModel.state.value!!.messageId)
            press(viewModel, NowPlayingEvent.Stop)

            assertNull(viewModel.state.value)
            assertNull(chat.state.playback)
            assertEquals(PlaybackSpeed.Faster, playbackSettings.playbackSpeed.value)
        }

    private companion object {
        const val VOICE_1 = 601
        const val VOICE_2 = 602
    }
}
