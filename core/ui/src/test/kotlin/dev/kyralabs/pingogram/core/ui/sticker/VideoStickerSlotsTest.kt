package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import androidx.compose.ui.platform.WindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The two video sticker slots of `docs/adr/0048-animated-content-plays-in-the-chat.md` with four video stickers on
 * screen: exactly two hold them and play, and each comes free whenever a playing sticker stops, so a waiting one plays.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VideoStickerSlotsTest {
    private val videoStill = MutableStateFlow(false)
    private val loop = MutableStateFlow(true)

    @Test
    fun `plays exactly two of four video stickers on screen, holding both slots`() =
        runTest {
            val stickers = stickers()
            val four = List(4) { play(stickers) }

            advanceTimeBy(PLAY_MILLIS)

            assertEquals(2, four.count { it.isPlaying() })
            assertEquals(0, stickers.videoSlots.availablePermits)
            stopAll(four, stickers)
        }

    @Test
    fun `gives a slot to a waiting video sticker when a playing one leaves the screen`() =
        runTest {
            val stickers = stickers()
            val four = List(4) { play(stickers) }
            advanceTimeBy(PLAY_MILLIS)
            val leaving = four.first { it.isPlaying() }

            leaving.onScreen = false
            advanceTimeBy(PLAY_MILLIS)

            assertEquals(2, four.count { it.isPlaying() })
            assertEquals(false, leaving.isPlaying())
            assertEquals(0, stickers.videoSlots.availablePermits)
            stopAll(four, stickers)
        }

    @Test
    fun `gives a slot to a waiting video sticker when a playing one ends its play with looping off`() =
        runTest {
            loop.value = false
            val stickers = stickers()
            val four = List(4) { play(stickers, frames = SHORT_FRAMES) }

            // Each plays its half second once, two at a time: all four have played within two seconds.
            advanceTimeBy(4 * PLAY_MILLIS)

            assertEquals(listOf(true, true, true, true), four.map { it.shown > 1 })
            assertEquals(2, stickers.videoSlots.availablePermits)
            stopAll(four, stickers)
        }

    @Test
    fun `frees both slots while video stickers hold still, and plays two again after`() =
        runTest {
            val stickers = stickers()
            val four = List(4) { play(stickers) }
            advanceTimeBy(PLAY_MILLIS)

            videoStill.value = true
            advanceTimeBy(PLAY_MILLIS)
            assertEquals(2, stickers.videoSlots.availablePermits)
            assertEquals(0, four.count { it.isPlaying() })

            videoStill.value = false
            advanceTimeBy(PLAY_MILLIS)
            assertEquals(2, four.count { it.isPlaying() })
            assertEquals(0, stickers.videoSlots.availablePermits)
            stopAll(four, stickers)
        }

    @Test
    fun `frees a slot when a playing video sticker is removed, and the waiting ones share both again`() =
        runTest {
            val stickers = stickers()
            val four = List(4) { play(stickers) }
            advanceTimeBy(PLAY_MILLIS)
            val removed = four.filter { it.isPlaying() }

            removed.forEach { it.job.cancel() }
            advanceTimeBy(PLAY_MILLIS)

            assertEquals(2, (four - removed.toSet()).count { it.isPlaying() })
            assertEquals(0, stickers.videoSlots.availablePermits)
            stopAll(four, stickers)
        }

    /** Cancels every sticker, as when the chat closes; both slots must then be free. */
    private fun TestScope.stopAll(
        four: List<Playing>,
        stickers: AnimatedStickers,
    ) {
        four.forEach { it.job.cancel() }
        advanceTimeBy(PLAY_MILLIS)
        assertEquals(AnimatedStickers.MAX_VIDEO_PLAYING, stickers.videoSlots.availablePermits)
    }

    private fun TestScope.stickers() =
        AnimatedStickers(
            FakeStickerFiles(),
            decoder = { null },
            renderDispatcher = Dispatchers.Unconfined,
            loop = loop,
            timeSource = testTimeSource,
            videoStill = videoStill,
            videoDispatcher = Dispatchers.Unconfined,
        )

    /** A video sticker on screen: drawn whenever it shows a frame or asks for a draw, until it leaves the screen. */
    private fun TestScope.play(
        stickers: AnimatedStickers,
        frames: Int = LONG_FRAMES,
    ): Playing {
        val draws = MutableStateFlow(0L)
        val playing = Playing()
        playing.player =
            StickerPlayer(stickers, FakeVideo(frames), SIZE, SIZE, draws) {
                playing.shown++
                playing.lastShownAt = testScheduler.currentTime
                if (playing.onScreen) draws.value++
            }
        playing.job = launch { playing.player.playOnScreen(FocusedWindow) { if (playing.onScreen) draws.value++ } }
        playing.scope = this
        return playing
    }

    private class Playing {
        lateinit var player: StickerPlayer
        lateinit var job: Job
        lateinit var scope: TestScope
        var shown = 0
        var lastShownAt = -1L
        var onScreen = true

        /** It showed a frame in the last few frames' time. */
        fun isPlaying() = shown > 1 && scope.testScheduler.currentTime - lastShownAt <= RECENT_MILLIS
    }

    /** A video sticker of [frameCount] frames at 30 frames per second that always draws. */
    private class FakeVideo(
        override val frameCount: Int,
    ) : StickerAnimation {
        override val frameRate = 30f
        override val byteCount = 1
        override val isVideo = true

        override fun newRenderer() = StickerFrameRenderer { _: Int, _: Bitmap -> true }
    }

    private object FocusedWindow : WindowInfo {
        override val isWindowFocused = true
    }

    private companion object {
        const val SIZE = 8
        const val PLAY_MILLIS = 1_000L

        /** Frames shown at most this long ago count as playing: a few frames at 30 frames per second. */
        const val RECENT_MILLIS = 100L

        /** Ten seconds: it plays throughout a test. */
        const val LONG_FRAMES = 300

        /** Half a second. */
        const val SHORT_FRAMES = 15
    }
}
