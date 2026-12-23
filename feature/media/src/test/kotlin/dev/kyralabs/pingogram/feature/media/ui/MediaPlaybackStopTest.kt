package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.feature.media.ui.player.PlaySource
import dev.kyralabs.pingogram.feature.media.ui.player.VideoKind
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Turning the page away from a video: its surface stays, and the next video waits, until the player has let go of
 * it. A surface that leaves sooner makes the main thread wait for the playback thread to free the decoder.
 */
class MediaPlaybackStopTest {
    private val player = FakeVideoPlayer()

    private fun TestScope.playback() =
        MediaPlayback(player, backgroundScope) {}.apply {
            setStarted(true)
            show(FIRST)
            player.holdsStops = true
        }

    @Test
    fun `a video turned away from stays the one in the player until the player has let go of it`() =
        runTest {
            val playback = playback()

            playback.show(null)

            assertEquals(listOf("play:/first.mp4:Video", "stop"), player.calls)
            assertEquals("its surface left with the stop", FIRST.messageId, playback.state.value?.messageId)
            player.finishStop()
            assertNull(playback.state.value)
        }

    @Test
    fun `the next video starts as the player lets go of the last one, not before`() =
        runTest {
            val playback = playback()

            playback.show(SECOND)

            assertEquals(listOf("play:/first.mp4:Video", "stop"), player.calls)
            assertEquals(FIRST.messageId, playback.state.value?.messageId)
            player.finishStop()
            assertEquals(listOf("play:/first.mp4:Video", "stop", "play:/second.mp4:Video"), player.calls)
            assertEquals(SECOND.messageId, playback.state.value?.messageId)
            assertEquals(true, playback.state.value?.isPlaying)
        }

    @Test
    fun `of the videos turned to while the player lets go only the last one starts`() =
        runTest {
            val playback = playback()

            playback.show(SECOND)
            playback.show(THIRD)
            player.finishStop()

            assertEquals(listOf("play:/first.mp4:Video", "stop", "play:/third.mp4:Video"), player.calls)
            assertEquals(THIRD.messageId, playback.state.value?.messageId)
        }

    @Test
    fun `a video turned to does not start once the player lets go if the screen stopped meanwhile`() =
        runTest {
            val playback = playback()

            playback.show(SECOND)
            playback.setStarted(false)
            player.finishStop()

            assertEquals(listOf("play:/first.mp4:Video", "stop"), player.calls)
            assertEquals(SECOND.messageId, playback.state.value?.messageId)
            assertEquals(false, playback.state.value?.isPlaying)
            playback.setStarted(true)
            assertEquals("play:/second.mp4:Video", player.calls.last())
        }

    @Test
    fun `a stream cancelled just before the page turns holds the next video back too`() =
        runTest {
            val playback = playback()

            playback.cancelStream()
            playback.show(SECOND)

            assertEquals(listOf("play:/first.mp4:Video", "stop"), player.calls)
            player.finishStop()
            assertEquals("play:/second.mp4:Video", player.calls.last())
        }

    @Test
    fun `with a player that lets go at once the next video starts in the same call`() =
        runTest {
            val playback = playback()
            player.holdsStops = false

            playback.show(SECOND)

            assertEquals(listOf("play:/first.mp4:Video", "stop", "play:/second.mp4:Video"), player.calls)
            assertEquals(SECOND.messageId, playback.state.value?.messageId)
        }

    private companion object {
        val FIRST = target(1, "/first.mp4")
        val SECOND = target(2, "/second.mp4")
        val THIRD = target(3, "/third.mp4")

        fun target(
            messageId: Long,
            path: String,
        ) = PlayTarget(messageId, PlaySource.File(path), VideoKind.Video, durationMillis = 10_000)
    }
}
