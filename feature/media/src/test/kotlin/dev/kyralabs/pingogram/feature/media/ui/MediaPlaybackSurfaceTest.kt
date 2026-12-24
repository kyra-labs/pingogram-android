package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.feature.media.ui.player.PlaySource
import dev.kyralabs.pingogram.feature.media.ui.player.VideoKind
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Taking the video surface from the player once it has let go of a stopped video: only where that surface is about to
 * leave its page, and before the next video is given to the player.
 */
class MediaPlaybackSurfaceTest {
    private val player = FakeVideoPlayer()

    private fun TestScope.playback(first: PlayTarget = FIRST) =
        MediaPlayback(player, backgroundScope) {}.apply {
            setStarted(true)
            show(first)
            player.holdsStops = true
        }

    @Test
    fun `from one video to the next the surface is taken once, before the next one is played`() =
        runTest {
            val playback = playback()

            playback.show(SECOND)

            assertEquals(emptyList<List<String>>(), player.detaches)
            player.finishStop()
            assertEquals(listOf(listOf("play:/first.mp4:Video", "stop")), player.detaches)
            assertEquals("play:/second.mp4:Video", player.calls.last())
        }

    @Test
    fun `from a video to nothing the surface is taken as the player lets go`() =
        runTest {
            val playback = playback()

            playback.show(null)

            assertEquals(emptyList<List<String>>(), player.detaches)
            player.finishStop()
            assertEquals(listOf(listOf("play:/first.mp4:Video", "stop")), player.detaches)
            assertNull(playback.state.value)
        }

    @Test
    fun `the same message with another source keeps its surface`() =
        runTest {
            val playback = playback(FIRST.copy(source = PlaySource.Stream(STREAM_FILE_ID)))

            playback.show(FIRST)
            player.finishStop()

            assertEquals(emptyList<List<String>>(), player.detaches)
            assertEquals(listOf("play:stream:7:Video", "stop", "play:/first.mp4:Video"), player.calls)
            assertEquals(FIRST.messageId, playback.state.value?.messageId)
        }

    @Test
    fun `a cancelled stream keeps its surface, also once played again`() =
        runTest {
            val playback = playback(FIRST.copy(source = PlaySource.Stream(STREAM_FILE_ID)))

            playback.cancelStream()
            player.finishStop()

            assertEquals(emptyList<List<String>>(), player.detaches)
            assertEquals(true, playback.state.value?.waitsForTap)
            playback.playPause()
            assertEquals(emptyList<List<String>>(), player.detaches)
            assertEquals(listOf("play:stream:7:Video", "stop", "play:stream:7:Video"), player.calls)
        }

    @Test
    fun `a video turned back to before the player lets go keeps its surface`() =
        runTest {
            val playback = playback()

            playback.show(null)
            playback.show(FIRST)
            player.finishStop()

            assertEquals(emptyList<List<String>>(), player.detaches)
            assertEquals(listOf("play:/first.mp4:Video", "stop", "play:/first.mp4:Video"), player.calls)
            assertEquals(FIRST.messageId, playback.state.value?.messageId)
        }

    @Test
    fun `with a player that lets go at once the surface is still taken before the next video is played`() =
        runTest {
            val playback = playback()
            player.holdsStops = false

            playback.show(SECOND)

            assertEquals(listOf(listOf("play:/first.mp4:Video", "stop")), player.detaches)
            assertEquals("play:/second.mp4:Video", player.calls.last())
        }

    private companion object {
        const val STREAM_FILE_ID = 7
        val FIRST = target(1, "/first.mp4")
        val SECOND = target(2, "/second.mp4")

        fun target(
            messageId: Long,
            path: String,
        ) = PlayTarget(messageId, PlaySource.File(path), VideoKind.Video, durationMillis = 10_000)
    }
}
