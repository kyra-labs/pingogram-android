package dev.kyralabs.pingogram.core.ui.sticker

import androidx.compose.ui.platform.WindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The limits [AnimatedStickers] and [StickerPlayer] put on video stickers (`docs/adr/0048-animated-content-plays-in-
 * the-chat.md`), with animations that record what they draw and free.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VideoStickerPlaybackTest {
    private val videoStill = MutableStateFlow(false)

    @Test
    fun `plays at most two video stickers at once, apart from the other stickers`() =
        runTest {
            val stickers = stickers()
            val videos = List(3) { play(stickers, FakeAnimation(isVideo = true)) }
            val other = play(stickers, FakeAnimation(isVideo = false))

            advanceTimeBy(PLAY_MILLIS)
            assertEquals(listOf(true, true, false), videos.map { it.shown > 1 })
            assertTrue(other.shown > 1)

            videos[0].job.cancel()
            advanceTimeBy(PLAY_MILLIS)
            assertTrue("shown ${videos[2].shown}", videos[2].shown > 1)
            (videos + other).forEach { it.job.cancel() }
        }

    @Test
    fun `holds video stickers still while the others play`() =
        runTest {
            videoStill.value = true
            val stickers = stickers()
            val video = play(stickers, FakeAnimation(isVideo = true))
            val other = play(stickers, FakeAnimation(isVideo = false))

            advanceTimeBy(PLAY_MILLIS)

            assertEquals(0, video.shown)
            assertTrue(other.shown > 1)
            listOf(video, other).forEach { it.job.cancel() }
        }

    @Test
    fun `frees a video sticker's decoders whenever it stops, and after drawing a first frame`() =
        runTest {
            val stickers = stickers()
            val animation = FakeAnimation(isVideo = true)
            val video = play(stickers, animation)
            advanceTimeBy(PLAY_MILLIS)
            assertEquals(0, animation.releases)

            videoStill.value = true
            advanceTimeBy(SHORT_MILLIS)
            // Once as it stops, once after drawing the first frame it rests on.
            assertEquals(2, animation.releases)
            assertEquals(0, video.player.frame)

            videoStill.value = false
            advanceTimeBy(PLAY_MILLIS)
            video.job.cancel()
            advanceTimeBy(SHORT_MILLIS)
            assertEquals(3, animation.releases)

            stickers.firstFrame(FILE_ID, animation, SIZE, SIZE)
            assertEquals(4, animation.releases)
        }

    @Test
    fun `slows a video sticker that keeps running late to 15 frames per second`() =
        runTest {
            val frames = framesAfterRunningLate(FakeAnimation(isVideo = true))

            assertEquals(listOf(SLOW_STEP), frames.zipWithNext { a, b -> b - a }.distinct())
        }

    @Test
    fun `keeps other stickers at their pace after running late`() =
        runTest {
            val frames = framesAfterRunningLate(FakeAnimation(isVideo = false))

            assertEquals(listOf(1), frames.zipWithNext { a, b -> b - a }.distinct())
        }

    /** The frames [animation] shows on time after drawing each of its frames late for a while. */
    private suspend fun TestScope.framesAfterRunningLate(animation: FakeAnimation): List<Int> {
        val stickers = stickers()
        var lateMillis = LATE_DRAW_MILLIS
        val draws = MutableStateFlow(0L)
        val frames = mutableListOf<Int>()
        lateinit var player: StickerPlayer
        player =
            StickerPlayer(stickers, FILE_ID, animation, SIZE, SIZE, draws) {
                frames += player.frame
                launch {
                    delay(lateMillis)
                    draws.value++
                }
            }
        val job = launch { player.playOnScreen(FocusedWindow) { draws.value++ } }
        advanceTimeBy(LATE_PHASE_MILLIS)
        lateMillis = 0
        advanceTimeBy(SHORT_MILLIS)
        frames.clear()
        advanceTimeBy(PLAY_MILLIS)
        job.cancel()
        return frames.toList()
    }

    private fun TestScope.stickers() =
        AnimatedStickers(
            FakeStickerFiles(),
            decoder = { null },
            renderDispatcher = Dispatchers.Unconfined,
            timeSource = testTimeSource,
            videoStill = videoStill,
            videoDispatcher = Dispatchers.Unconfined,
        )

    private fun TestScope.play(
        stickers: AnimatedStickers,
        animation: FakeAnimation,
    ): Playing {
        val draws = MutableStateFlow(0L)
        val playing = Playing()
        playing.player =
            StickerPlayer(stickers, FILE_ID, animation, SIZE, SIZE, draws) {
                playing.shown++
                draws.value++
            }
        playing.job = launch { playing.player.playOnScreen(FocusedWindow) { draws.value++ } }
        return playing
    }

    private class Playing {
        lateinit var player: StickerPlayer
        lateinit var job: Job
        var shown = 0
    }

    /** A long animation at 30 frames per second whose renderers count how often they free what they hold. */
    private class FakeAnimation(
        override val isVideo: Boolean,
    ) : StickerAnimation {
        override val frameCount = 300
        override val frameRate = 30f
        override val byteCount = 1
        var releases = 0

        override fun newRenderer() =
            object : StickerFrameRenderer {
                override fun render(
                    frame: Int,
                    bitmap: android.graphics.Bitmap,
                ) = true

                override fun release() {
                    releases++
                }
            }
    }

    private object FocusedWindow : WindowInfo {
        override val isWindowFocused = true
    }

    private companion object {
        const val FILE_ID = 7
        const val SIZE = 8
        const val PLAY_MILLIS = 500L
        const val SHORT_MILLIS = 100L

        /** Each frame drawn over two frames late: nearly every next one is skipped. */
        const val LATE_DRAW_MILLIS = 70L
        const val LATE_PHASE_MILLIS = 1_500L

        /** 30 frames per second at 15: every other frame. */
        const val SLOW_STEP = 2
    }
}
