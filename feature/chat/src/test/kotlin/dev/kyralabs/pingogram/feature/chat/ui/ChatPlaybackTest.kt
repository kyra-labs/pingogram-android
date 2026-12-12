package dev.kyralabs.pingogram.feature.chat.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSpeed
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.player.MessageOrigin
import dev.kyralabs.pingogram.feature.chat.ui.player.NowPlaying
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Voice messages and songs playing in [ChatViewModel] ([ChatPlayback]) on a fake player: one at a time, downloading
 * first, the next voice message after one ends, the progress ticking without re-emitting the state, the speed, playing
 * on in the background with the media controls; one player in the app, which every screen shares.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatPlaybackTest : ChatViewModelHarness() {
    private fun voice(fileId: Int) =
        ContentPreviewData.voiceNote(isListened = true).let { content ->
            content.copy(voiceNote = content.voiceNote.copy(file = FileRef(fileId, size = 4)))
        }

    private val song = ContentPreviewData.audio

    private fun downloaded(fileId: Int) = files.setFile(fileId, FileState.Downloaded(path = "/f$fileId", size = 4))

    /** A chat with voice messages 1 and 3 (files 501 and 503), a text 2 and a song 4 (file 700), all downloaded. */
    private fun TestScope.chatWithAudio(): ChatViewModel {
        listOf(VOICE_1, VOICE_3, song.audio.file.id).forEach(::downloaded)
        return showing(
            chat(),
            history(
                message(1, content = voice(VOICE_1)),
                message(2),
                message(3, content = voice(VOICE_3)),
                message(4, content = song),
            ),
        )
    }

    private fun play(messageId: Long) = ChatEvent.PlayPause(messageId, fileId = 0)

    private val ChatViewModel.playback get() = state.playback

    private val ChatViewModel.progress get() = playback?.playback?.progress?.invoke()

    /** Lets the progress ticker run once. */
    private fun TestScope.tick() {
        advanceTimeBy(TICK)
        runCurrent()
    }

    // Play, pause and seek

    @Test
    fun `playing a downloaded voice message plays its file as speech`() =
        runViewModelTest {
            val viewModel = chatWithAudio()

            send(viewModel, play(1))

            assertEquals(listOf("play:/f$VOICE_1:Speech:0"), player.calls)
            assertEquals(1L, viewModel.playback?.messageId)
            assertTrue(viewModel.playback?.playback?.isPlaying == true)
        }

    @Test
    fun `a song plays as music`() =
        runViewModelTest {
            val viewModel = chatWithAudio()

            send(viewModel, play(4))

            assertEquals(listOf("play:/f${song.audio.file.id}:Music:0"), player.calls)
        }

    @Test
    fun `playing it again pauses, and once more plays on`() =
        runViewModelTest {
            val viewModel = chatWithAudio()

            send(viewModel, play(1), play(1))
            assertFalse(viewModel.playback!!.playback.isPlaying)
            send(viewModel, play(1))

            assertEquals(listOf("play:/f$VOICE_1:Speech:0", "pause", "resume"), player.calls)
            assertTrue(viewModel.playback!!.playback.isPlaying)
        }

    @Test
    fun `playing another message stops the one playing`() =
        runViewModelTest {
            val viewModel = chatWithAudio()

            send(viewModel, play(1), play(4))

            assertEquals(
                listOf("play:/f$VOICE_1:Speech:0", "stop", "play:/f${song.audio.file.id}:Music:0"),
                player.calls,
            )
            assertEquals(4L, viewModel.playback?.messageId)
        }

    @Test
    fun `seeking moves the player and shows the position at once`() =
        runViewModelTest {
            player.durationMillis = 40_000
            val viewModel = chatWithAudio()
            send(viewModel, play(1))

            send(viewModel, ChatEvent.Seek(messageId = 1, fraction = 0.25f))

            assertEquals("seek:10000", player.calls.last())
            assertEquals(0.25f, viewModel.progress)
        }

    @Test
    fun `seeking a message that is not playing plays it from there`() =
        runViewModelTest {
            val viewModel = chatWithAudio()

            // Its length is 42 seconds while the player does not know it.
            send(viewModel, ChatEvent.Seek(messageId = 3, fraction = 0.5f))

            assertEquals(listOf("play:/f$VOICE_3:Speech:21000"), player.calls)
            assertEquals(3L, viewModel.playback?.messageId)
        }

    // Progress

    @Test
    fun `the progress follows the player while it plays`() =
        runViewModelTest {
            player.durationMillis = 40_000
            val viewModel = chatWithAudio()
            send(viewModel, play(1))

            player.positionMillis = 10_000
            tick()

            assertEquals(0.25f, viewModel.progress)
        }

    @Test
    fun `ticks move the progress without emitting a new state`() =
        runViewModelTest {
            player.durationMillis = 40_000
            val viewModel = chatWithAudio()
            send(viewModel, play(1))
            val states = mutableListOf<ChatUiState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect(states::add) }

            repeat(SECOND / TICK.toInt()) { index ->
                player.positionMillis = index * TICK
                tick()
            }

            assertEquals(1, states.size)
            assertTrue(viewModel.progress!! > 0f)
        }

    @Test
    fun `nothing ticks while paused`() =
        runViewModelTest {
            player.durationMillis = 40_000
            val viewModel = chatWithAudio()
            send(viewModel, play(1))
            player.positionMillis = 10_000
            send(viewModel, play(1))

            player.positionMillis = 20_000
            advanceTimeBy(SECOND.toLong())

            assertEquals(0.25f, viewModel.progress)
        }

    // The end

    @Test
    fun `a voice message that ends plays the next newer voice message`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(1))

            player.end()
            runCurrent()

            assertEquals(listOf("play:/f$VOICE_1:Speech:0", "stop", "play:/f$VOICE_3:Speech:0"), player.calls)
            assertEquals(3L, viewModel.playback?.messageId)
        }

    @Test
    fun `the next voice message is the one the chat's search finds, loaded or not`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            downloaded(UNLOADED_VOICE)
            sharedMedia.found = { _, _, _, _ -> message(9, content = voice(UNLOADED_VOICE)) }
            send(viewModel, play(3))

            player.end()
            runCurrent()

            val chat = ChatFixtures.PRIVATE_CHAT
            assertEquals(listOf("$chat:Voice:3:older:null", "$chat:Voice:3:newer:null"), sharedMedia.searches.take(2))
            assertEquals("play:/f$UNLOADED_VOICE:Speech:0", player.calls.last())
            assertEquals(9L, viewModel.playback?.messageId)
        }

    @Test
    fun `the newest voice message stops at its end`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(3))

            player.end()
            runCurrent()

            assertEquals(listOf("play:/f$VOICE_3:Speech:0", "stop"), player.calls)
            assertNull(viewModel.playback)
        }

    @Test
    fun `a song that ends plays nothing after it`() =
        runViewModelTest {
            downloaded(VOICE_3)
            downloaded(song.audio.file.id)
            val viewModel =
                showing(chat(), history(message(1, content = song), message(3, content = voice(VOICE_3))))
            send(viewModel, play(1))

            player.end()
            runCurrent()

            assertEquals(listOf("play:/f${song.audio.file.id}:Music:0", "stop"), player.calls)
            assertNull(viewModel.playback)
        }

    // Downloads

    @Test
    fun `a file that is not on the device downloads first, then plays`() =
        runViewModelTest {
            files.setFile(VOICE_1, FileState.NotDownloaded(size = 4, canBeDownloaded = true))
            val viewModel = showing(chat(), history(message(1, content = voice(VOICE_1))))

            send(viewModel, play(1))

            assertEquals(listOf("download:$VOICE_1:Visible"), files.calls)
            assertTrue(player.calls.isEmpty())
            // Shown as playing meanwhile, so the button pauses.
            assertTrue(viewModel.playback!!.playback.isPlaying)

            downloaded(VOICE_1)
            runCurrent()

            assertEquals(listOf("play:/f$VOICE_1:Speech:0"), player.calls)
        }

    @Test
    fun `a file that already downloads is not asked for again`() =
        runViewModelTest {
            files.setFile(VOICE_1, FileState.Downloading(downloadedSize = 1, size = 4, isActive = true))
            val viewModel = showing(chat(), history(message(1, content = voice(VOICE_1))))

            send(viewModel, play(1))
            downloaded(VOICE_1)
            runCurrent()

            assertTrue(files.calls.isEmpty())
            assertEquals(listOf("play:/f$VOICE_1:Speech:0"), player.calls)
        }

    @Test
    fun `pausing while the file downloads stops waiting for it, not the download`() =
        runViewModelTest {
            files.setFile(VOICE_1, FileState.NotDownloaded(size = 4, canBeDownloaded = true))
            val viewModel = showing(chat(), history(message(1, content = voice(VOICE_1))))

            send(viewModel, play(1), play(1))
            downloaded(VOICE_1)
            runCurrent()

            assertEquals(listOf("download:$VOICE_1:Visible"), files.calls)
            assertTrue(player.calls.isEmpty())
            assertNull(viewModel.playback)
        }

    @Test
    fun `a download that cannot start shows its error and plays nothing`() =
        runViewModelTest {
            files.setFile(VOICE_1, FileState.NotDownloaded(size = 4, canBeDownloaded = true))
            files.onDownload = { Outcome.Failure(DomainError.Network) }
            val viewModel = showing(chat(), history(message(1, content = voice(VOICE_1))))

            viewModel.effects.test {
                send(viewModel, play(1))
                assertEquals(ChatEffect.ShowError(DomainError.Network), awaitItem())
            }
            assertNull(viewModel.playback)
            assertTrue(player.calls.isEmpty())
        }

    @Test
    fun `a message that is not a voice message or song plays nothing`() =
        runViewModelTest {
            val viewModel = showing(chat(), history(message(1, content = MessageContent.Unsupported)))

            send(viewModel, play(1))

            assertNull(viewModel.playback)
            assertTrue(player.calls.isEmpty())
        }

    // The player and the screen

    @Test
    fun `the player pausing itself shows as paused`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(1))

            player.pauseBySystem()
            runCurrent()

            assertFalse(viewModel.playback!!.playback.isPlaying)
        }

    @Test
    fun `a file the player cannot play shows a snackbar and is logged without details`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(1))

            viewModel.effects.test {
                player.fail()
                assertEquals(ChatEffect.PlaybackFailed, awaitItem())
            }
            runCurrent()
            assertNull(viewModel.playback)
            assertEquals(listOf("Playback failed: Speech"), logged)
        }

    // In the background (NA-01)

    @Test
    fun `stopping the screen keeps a voice message playing, at the speaker until the screen shows again`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, ChatEvent.Started, play(1))

            send(viewModel, ChatEvent.Stopped)
            assertEquals(listOf("play:/f$VOICE_1:Speech:0"), player.calls)
            assertTrue(viewModel.playback!!.playback.isPlaying)
            assertFalse(player.onScreen)

            send(viewModel, ChatEvent.Started)
            assertTrue(player.onScreen)
        }

    @Test
    fun `stopping the screen while the file downloads plays it once it is there`() =
        runViewModelTest {
            files.setFile(VOICE_1, FileState.NotDownloaded(size = 4, canBeDownloaded = true))
            val viewModel = showing(chat(), history(message(1, content = voice(VOICE_1))))
            send(viewModel, ChatEvent.Started, play(1))

            send(viewModel, ChatEvent.Stopped)
            downloaded(VOICE_1)
            runCurrent()

            assertEquals(listOf("play:/f$VOICE_1:Speech:0"), player.calls)
        }

    @Test
    fun `a voice message plays on when its chat is left, and frees the player at its end`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(3))

            clear(viewModel)
            assertEquals(listOf("play:/f$VOICE_3:Speech:0"), player.calls)
            assertEquals(0, controls.released)

            player.end()
            runCurrent()

            assertEquals(listOf("play:/f$VOICE_3:Speech:0", "stop", "release"), player.calls)
            assertEquals(1, controls.released)
            assertNull(controls.playing)
        }

    @Test
    fun `what is paused when its chat is left stops, and frees the player`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(1), play(1))

            clear(viewModel)

            assertEquals(listOf("play:/f$VOICE_1:Speech:0", "pause", "stop", "release"), player.calls)
            assertEquals(1, controls.released)
        }

    @Test
    fun `the controls show what plays, and play, pause, seek and stop it`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            player.durationMillis = 10_000
            send(viewModel, play(1))
            val shown = controls.playing!!
            assertEquals(listOf(1L, true, true), listOf(shown.messageId, shown.isPlaying, shown.isLoaded))
            assertEquals(NowPlaying.Kind.Voice, shown.kind)

            controls.listener!!.onPause()
            runCurrent()
            assertFalse(viewModel.playback!!.playback.isPlaying || controls.playing!!.isPlaying)
            controls.listener!!.onPlay()
            runCurrent()
            assertTrue(viewModel.playback!!.playback.isPlaying && controls.playing!!.isPlaying)
            controls.listener!!.onSeek(positionMillis = 2_500)
            runCurrent()
            assertEquals(0.25f, viewModel.progress)
            controls.listener!!.onStop()
            runCurrent()

            assertEquals(
                listOf("play:/f$VOICE_1:Speech:0", "pause", "resume", "seek:2500", "stop", "release"),
                player.calls,
            )
            assertNull(viewModel.playback)
            assertEquals(1, controls.released)
        }

    @Test
    fun `a song shows its title and performer in the controls, at 1x`() =
        runViewModelTest {
            playbackSettings.playbackSpeed.value = PlaybackSpeed.Fastest
            val viewModel = chatWithAudio()

            send(viewModel, play(4))

            val shown = controls.playing!!
            assertEquals(NowPlaying.Kind.Song, shown.kind)
            assertEquals(song.audio.title to song.audio.performer, shown.title to shown.performer)
            assertEquals(1f, shown.speed)
        }

    @Test
    fun `the controls move to the chat's next and previous voice message`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(1))
            assertEquals(false to true, controls.playing!!.let { it.hasPrevious to it.hasNext })

            controls.listener!!.onNext()
            runCurrent()
            assertEquals(3L, viewModel.playback?.messageId)
            assertEquals(true to false, controls.playing!!.let { it.hasPrevious to it.hasNext })
            controls.listener!!.onPrevious()
            runCurrent()

            val first = "play:/f$VOICE_1:Speech:0"
            assertEquals(listOf(first, "stop", "play:/f$VOICE_3:Speech:0", "stop", first), player.calls)
            assertEquals(1L, viewModel.playback?.messageId)
        }

    @Test
    fun `a song's previous and next are the chat's songs`() =
        runViewModelTest {
            val viewModel = chatWithAudio()

            send(viewModel, play(4))

            assertEquals(false to false, controls.playing!!.let { it.hasPrevious to it.hasNext })
            val chat = ChatFixtures.PRIVATE_CHAT
            assertEquals(listOf("$chat:Music:4:older:null", "$chat:Music:4:newer:null"), sharedMedia.searches)
        }

    @Test
    fun `the controls say who sent what plays and where, once the search found it`() =
        runViewModelTest {
            val viewModel = chatWithAudio()

            send(viewModel, play(1))

            val origin = MessageOrigin(0, UiText.Plain("User ${ChatFixtures.ADA}"), "Chat ${ChatFixtures.PRIVATE_CHAT}")
            assertEquals(origin, controls.playing?.origin)
        }

    @Test
    fun `nothing plays on once the account logs out or another one becomes active`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(1))

            playbackAccount.end()
            runCurrent()

            assertEquals(listOf("play:/f$VOICE_1:Speech:0", "stop", "release"), player.calls)
            assertNull(viewModel.playback)
            assertEquals(1, controls.released)
        }

    // One player in the app

    /** A second chat, a group, with voice message 7 (file 507), downloaded, shown by a view model of its own. */
    private fun TestScope.groupWithVoice(): ChatViewModel {
        downloaded(GROUP_VOICE)
        chats.setChats(ChatFixtures.groupChat)
        messages.setHistory(ChatFixtures.GROUP_CHAT, history(message(7, content = voice(GROUP_VOICE))))
        return viewModel(ChatFixtures.GROUP_CHAT)
    }

    @Test
    fun `another chat's voice message stops the one playing, and each chat shows its own only`() =
        runViewModelTest {
            val conversation = chatWithAudio()
            val group = groupWithVoice()
            send(conversation, play(1))

            send(group, play(7))

            assertEquals(listOf("play:/f$VOICE_1:Speech:0", "stop", "play:/f$GROUP_VOICE:Speech:0"), player.calls)
            assertNull(conversation.playback)
            assertEquals(7L, group.playback?.messageId)
        }

    @Test
    fun `a chat that stops or is left keeps what another chat plays`() =
        runViewModelTest {
            val conversation = chatWithAudio()
            val group = groupWithVoice()
            send(conversation, ChatEvent.Started, play(1))
            send(group, play(7))

            send(conversation, ChatEvent.Stopped)
            clear(conversation)

            assertEquals("play:/f$GROUP_VOICE:Speech:0", player.calls.last())
            assertTrue(group.playback!!.playback.isPlaying)
        }

    @Test
    fun `two screens of one chat show the same message playing, and either pauses it`() =
        runViewModelTest {
            val conversation = chatWithAudio()
            val second = viewModel(ChatFixtures.PRIVATE_CHAT)
            send(conversation, play(1))
            assertEquals(1L, second.playback?.messageId)

            send(second, play(1))

            assertEquals(listOf("play:/f$VOICE_1:Speech:0", "pause"), player.calls)
            assertFalse(conversation.playback!!.playback.isPlaying)
        }

    // Round video messages

    private fun roundVideo(fileId: Int) =
        ContentPreviewData.videoNote(minithumbnail = null, isViewed = true).let { content ->
            content.copy(videoNote = content.videoNote.copy(file = FileRef(fileId, size = 4)))
        }

    /** A chat with voice message 1 (file 501) and round video message 2 (file 602), both downloaded. */
    private fun TestScope.chatWithRoundVideo(): ChatViewModel {
        listOf(VOICE_1, ROUND_VIDEO).forEach(::downloaded)
        return showing(
            chat(),
            history(message(1, content = voice(VOICE_1)), message(2, content = roundVideo(ROUND_VIDEO))),
        )
    }

    @Test
    fun `a round video message plays its file through the voice messages' player, and stays in it while paused`() =
        runViewModelTest {
            val viewModel = chatWithRoundVideo()

            send(viewModel, play(2))
            assertEquals(listOf("play:/f$ROUND_VIDEO:Speech:0"), player.calls)
            assertTrue(viewModel.playback!!.playback.isPlaying && viewModel.playback!!.playback.inPlayer)

            send(viewModel, play(2))
            assertEquals(2L, viewModel.playback?.messageId)
            assertFalse(viewModel.playback!!.playback.isPlaying)
            assertTrue(viewModel.playback!!.playback.inPlayer)
        }

    @Test
    fun `stopping the screen pauses a round video message, whose picture is on it`() =
        runViewModelTest {
            val viewModel = chatWithRoundVideo()
            send(viewModel, ChatEvent.Started, play(2))

            send(viewModel, ChatEvent.Stopped)

            assertEquals("pause", player.calls.last())
            assertFalse(viewModel.playback!!.playback.isPlaying)
            assertEquals(NowPlaying.Kind.RoundVideo, controls.playing?.kind)
        }

    @Test
    fun `a round video message and a voice message stop each other, one audio item at a time`() =
        runViewModelTest {
            val viewModel = chatWithRoundVideo()

            send(viewModel, play(1), play(2))
            assertEquals(2L, viewModel.playback?.messageId)
            send(viewModel, play(1))

            assertEquals(
                listOf(
                    "play:/f$VOICE_1:Speech:0",
                    "stop",
                    "play:/f$ROUND_VIDEO:Speech:0",
                    "stop",
                    "play:/f$VOICE_1:Speech:0",
                ),
                player.calls,
            )
            assertEquals(1L, viewModel.playback?.messageId)
        }

    @Test
    fun `a round video message that ends leaves the player, so it shrinks back`() =
        runViewModelTest {
            val viewModel = chatWithRoundVideo()
            send(viewModel, play(2))

            player.end()
            runCurrent()

            assertNull(viewModel.playback?.takeIf { it.messageId == 2L })
        }

    // Speed

    @Test
    fun `a voice message plays at the speed remembered for the app, which its chip shows`() =
        runViewModelTest {
            playbackSettings.playbackSpeed.value = PlaybackSpeed.Fastest
            val viewModel = chatWithAudio()

            send(viewModel, play(1))

            assertEquals(2f, player.speed)
            assertEquals(PlaybackSpeed.Fastest, viewModel.playback?.playback?.speed)
        }

    @Test
    fun `the speed chip goes from 1x to 1_5x to 2x and back, at once and remembered for the app`() =
        runViewModelTest {
            val viewModel = chatWithRoundVideo()
            send(viewModel, play(2))

            val speeds =
                List(3) {
                    send(viewModel, ChatEvent.ChangePlaybackSpeed)
                    Triple(player.speed, viewModel.playback?.playback?.speed, playbackSettings.playbackSpeed.value)
                }

            assertEquals(
                listOf(
                    Triple(1.5f, PlaybackSpeed.Faster, PlaybackSpeed.Faster),
                    Triple(2f, PlaybackSpeed.Fastest, PlaybackSpeed.Fastest),
                    Triple(1f, PlaybackSpeed.Normal, PlaybackSpeed.Normal),
                ),
                speeds,
            )
        }

    @Test
    fun `the speed changed plays the next message too`() =
        runViewModelTest {
            val viewModel = chatWithRoundVideo()
            send(viewModel, play(2), ChatEvent.ChangePlaybackSpeed)

            send(viewModel, play(1))

            assertEquals(1L, viewModel.playback?.messageId)
            assertEquals(PlaybackSpeed.Faster, viewModel.playback?.playback?.speed)
            assertEquals(1.5f, player.speed)
        }

    @Test
    fun `a speed that cannot be saved shows the error`() =
        runViewModelTest {
            val viewModel = chatWithAudio()
            send(viewModel, play(1))
            playbackSettings.failure = DomainError.Unknown(code = 0, message = "disk full")

            viewModel.effects.test {
                send(viewModel, ChatEvent.ChangePlaybackSpeed)
                assertEquals(ChatEffect.ShowError(DomainError.Unknown(code = 0, message = "disk full")), awaitItem())
            }
        }

    private companion object {
        const val ROUND_VIDEO = 602
        const val VOICE_1 = 501
        const val VOICE_3 = 503
        const val GROUP_VOICE = 507
        const val UNLOADED_VOICE = 509
        const val TICK = 32L
        const val SECOND = 1000
    }
}
