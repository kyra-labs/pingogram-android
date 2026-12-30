package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.WindowInfo
import dev.kyralabs.pingogram.core.domain.model.FileState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.coroutines.CoroutineContext

/**
 * Stickers that play together show their frames at the same moments, 30 a second at most, whenever each of them
 * started, so the window draws once for all of them (`docs/PERFORMANCE.md` §4): each at its own speed, a late frame
 * skipped.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StickerClockTest {
    private val files = FakeStickerFiles().apply { state.value = FileState.Downloaded("a.tgs", size = 100) }

    @Test
    fun `eight stickers that started at different moments show their frames at the same ones`() =
        runTest {
            val stickers = stickers()
            val playing = List(8) { index -> play(stickers, startsAt = index * 7L) }
            advanceTimeBy(500)
            playing.forEach { it.shownAt.clear() }

            advanceTimeBy(1_000)
            playing.forEach { it.job.cancel() }

            val moments = playing.flatMap { it.shownAt }.toSortedSet()
            assertTrue("${moments.size} moments: $moments", moments.size in 29..31)
            playing.forEach { assertEquals(moments.toList(), it.shownAt) }
        }

    @Test
    fun `each sticker keeps its own speed`() =
        runTest {
            val stickers = stickers()
            val rates = listOf(60f, 50f, 30f, 24f, 10f)
            val playing = rates.map { play(stickers, frameRate = it) }

            advanceTimeBy(10_000)
            playing.forEach { it.job.cancel() }

            playing.zip(rates) { sticker, rate ->
                // Two ticks to start in, and the frames it moves on by at a time.
                val due = 10 * rate
                val frame = sticker.player.frame
                assertTrue("At $rate a second: frame $frame, due $due", frame <= due && frame >= due - rate / 15 - 2)
            }
        }

    @Test
    fun `stickers of different speeds show their frames at the same moments`() =
        runTest {
            val stickers = stickers()
            val fast = play(stickers, frameRate = 60f)
            val slow = play(stickers, startsAt = 11, frameRate = 24f)

            advanceTimeBy(3_000)
            listOf(fast, slow).forEach { it.job.cancel() }

            assertEquals(emptyList<Long>(), slow.shownAt - fast.shownAt.toSet())
        }

    @Test
    fun `a frame that renders late shows as soon as it is ready, and the next ones keep the pace`() =
        runTest {
            val stickers = stickers(renderDispatcher = slowDispatcher(millis = 50))
            val sticker = play(stickers, frameRate = 60f)

            advanceTimeBy(10_000)
            sticker.job.cancel()

            assertTrue("${sticker.shownAt.size} frames", sticker.shownAt.size in 100..201)
            assertTrue("frame ${sticker.player.frame}", sticker.player.frame in 590..600)
        }

    @Test
    fun `a sticker that leaves does not hold up the others`() =
        runTest {
            val stickers = stickers()
            val leaving = play(stickers)
            val staying = play(stickers, startsAt = 5)
            advanceTimeBy(510)

            leaving.job.cancel()
            staying.shownAt.clear()
            advanceTimeBy(1_000)
            staying.job.cancel()

            assertTrue("${staying.shownAt.size} frames", staying.shownAt.size in 29..31)
        }

    @Test
    fun `a window slower than the ticks shows the frames due by its own draws`() =
        runTest {
            val stickers = stickers()
            val sticker = play(stickers, frameRate = 60f, drawnAfter = 100)

            advanceTimeBy(10_000)
            sticker.job.cancel()

            assertTrue("${sticker.shownAt.size} frames", sticker.shownAt.size in 98..101)
            assertTrue("frame ${sticker.player.frame}", sticker.player.frame in 590..600)
        }

    @Test
    fun `a sticker stopped while a frame waits for its moment goes on without drawing into the one showing`() =
        runTest {
            val stickers = stickers()
            var playing = play(stickers)

            repeat(8) { stop ->
                advanceTimeBy(100L + stop * 5)
                playing.job.cancel()
                playing = playing.goOn(this)
            }
            advanceTimeBy(100)
            playing.job.cancel()

            assertTrue("${playing.shownAt.size} frames", playing.shownAt.size > 8)
            assertEquals(0, playing.animation.drawnIntoShowing)
        }

    @Test
    fun `an emoji status plays its two turns on the ticks, its last frame as long as the others, then rests`() =
        runTest {
            val stickers = stickers()
            val statuses = List(2) { play(stickers, startsAt = it * 11L, turns = 2, frameCount = 20) }

            advanceTimeBy(5_000)

            statuses.forEach { status ->
                assertEquals(TURN + 0 + TURN + 0, status.frames)
                val apart = status.shownAt.zipWithNext { one, next -> next - one }
                assertTrue("Apart: $apart", apart.all { it in 33L..34L })
            }
            assertEquals(1, statuses.flatMap { it.shownAt }.distinct().size - statuses[0].shownAt.size)
            val draws = statuses.map { it.draws.value }
            advanceTimeBy(5_000)
            assertEquals("Draws at rest", draws, statuses.map { it.draws.value })
            statuses.forEach { it.job.cancel() }
        }

    @Test
    fun `turns count by the clock where late frames are skipped`() =
        runTest {
            // The end of a turn skipped now and then, and by the slowest whole turns of a third of a second.
            for (late in listOf(50L, 120L, 400L, 700L)) {
                val status = play(stickers(slowDispatcher(late)), turns = 2, frameCount = 20)
                val start = currentTime

                advanceTimeBy(5_000)
                status.job.cancel()

                val frames = status.frames
                assertEquals("$late ms late: $frames", 0, frames.last())
                val ends = frames.zipWithNext().count { (one, next) -> next < one }
                assertTrue("$late ms late: $frames", if (late < 333) ends == 2 else ends in 1..2)
                val restsAfter = status.shownAt.last() - start
                assertTrue("$late ms late: rests after $restsAfter ms", restsAfter in 660..700 + 3 * late)
            }
        }

    @Test
    fun `a turn's end counts once where the focus goes just before it`() =
        runTest {
            var isFocused by mutableStateOf(true)
            val window =
                object : WindowInfo {
                    override val isWindowFocused get() = isFocused
                }
            var stops = 0
            val status =
                play(stickers(), turns = 2, frameCount = 20, window = window) { frame ->
                    if (frame == TURN.last() && stops++ == 0) isFocused = false
                }
            advanceTimeBy(1_000)
            assertEquals(TURN, status.frames)

            isFocused = true
            Snapshot.sendApplyNotifications()
            advanceTimeBy(5_000)
            status.job.cancel()

            assertEquals(TURN + 0 + TURN + 0, status.frames)
        }

    private fun TestScope.stickers(renderDispatcher: CoroutineDispatcher = Dispatchers.Unconfined) =
        AnimatedStickers(files, { null }, renderDispatcher, timeSource = testTimeSource)

    /** Renders every frame [millis] late, on the test's clock. */
    private fun TestScope.slowDispatcher(millis: Long) =
        object : CoroutineDispatcher() {
            override fun dispatch(
                context: CoroutineContext,
                block: Runnable,
            ) {
                launch {
                    delay(millis)
                    block.run()
                }
            }
        }

    /** A sticker that starts to play after [startsAt] ms, each frame drawn as it is shown. */
    private fun TestScope.play(
        stickers: AnimatedStickers,
        startsAt: Long = 0,
        frameRate: Float = 60f,
        drawnAfter: Long = 0,
        turns: Int? = null,
        frameCount: Int = 10_000,
        window: WindowInfo = FocusedWindow,
        onShow: (frame: Int) -> Unit = {},
    ): Playing {
        val draws = MutableStateFlow(0L)
        val shownAt = mutableListOf<Long>()
        val frames = mutableListOf<Int>()
        val animation = Animation(frameRate, frameCount)
        lateinit var player: StickerPlayer
        player =
            StickerPlayer(stickers, animation, 1, 1, draws, turns = turns) { image ->
                shownAt += currentTime
                frames += player.frame
                onShow(player.frame)
                animation.showing = image.asAndroidBitmap()
                launch {
                    delay(drawnAfter)
                    draws.value++
                }
            }
        val job =
            launch {
                delay(startsAt)
                player.playOnScreen(window) { draws.value++ }
            }
        return Playing(player, animation, draws, shownAt, frames, job)
    }

    private class Playing(
        val player: StickerPlayer,
        val animation: Animation,
        val draws: MutableStateFlow<Long>,
        val shownAt: MutableList<Long>,
        val frames: List<Int>,
        val job: Job,
    ) {
        /** The same sticker, playing again. */
        fun goOn(scope: TestScope) =
            Playing(
                player,
                animation,
                draws,
                shownAt,
                frames,
                scope.launch { player.playOnScreen(FocusedWindow) { draws.value++ } },
            )
    }

    private object FocusedWindow : WindowInfo {
        override val isWindowFocused = true
    }

    private class Animation(
        override val frameRate: Float,
        override val frameCount: Int,
    ) : StickerAnimation {
        override val byteCount = 1

        /** The bitmap on screen, and how many frames were drawn into it while it was. */
        var showing: Bitmap? = null
        var drawnIntoShowing = 0

        override fun newRenderer() =
            StickerFrameRenderer { _: Int, bitmap: Bitmap ->
                if (bitmap === showing) drawnIntoShowing++
                true
            }
    }

    private companion object {
        /** The frames of one turn of 20 at 60 a second, every second one, after the first. */
        val TURN = (2..18 step 2).toList()
    }
}
