package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.domain.model.FileState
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Effects ([StickerEffectPlayer]) among looping stickers: each plays once in a place of its own or one a sticker lends
 * it, and the place comes back however the effect ends (`docs/PERFORMANCE.md` §4).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StickerEffectPlayerTest {
    private val files = FakeStickerFiles().apply { state.value = FileState.Downloaded("effect.tgs", size = 100) }
    private val still = MutableStateFlow(false)
    private val loop = MutableStateFlow(true)
    private val drawn = mutableListOf<Int>()
    private val sides = mutableSetOf<IntSize>()

    @Test
    fun `plays each frame once from the first to the last, whether or not stickers loop`() =
        runTest {
            for (looping in listOf(true, false)) {
                loop.value = looping
                drawn.clear()
                val effect = effect(stickers())

                advanceTimeBy(EFFECT_MILLIS + FRAME_MILLIS)

                assertEquals((0 until EFFECT_FRAMES).toList(), drawn)
                assertEquals(1, effect.starts)
                assertTrue(effect.job.isCompleted)
            }
        }

    @Test
    fun `draws a large effect into bitmaps of 512 pixels a side, and a small one at its size`() =
        runTest {
            effect(stickers(), size = IntSize(1_176, 588))
            effect(stickers(), size = IntSize(100, 80))
            advanceTimeBy(EFFECT_MILLIS)

            assertEquals(setOf(IntSize(512, 256), IntSize(100, 80)), sides)
        }

    @Test
    fun `frees its bitmaps when it is over`() =
        runTest {
            val stickers = stickers()
            val draws = MutableStateFlow(0L)
            val player = StickerPlayer(stickers, Animation(EFFECT_FRAMES), SIDE, SIDE, draws) { draws.value++ }
            val playing = launch { player.playOnce(FocusedWindow) {} }

            advanceTimeBy(EFFECT_MILLIS / 2)
            assertEquals(2, player.frames.bitmapCount)
            advanceTimeBy(EFFECT_MILLIS)

            assertTrue(playing.isCompleted)
            assertEquals(0, player.frames.bitmapCount)
        }

    @Test
    fun `with all places taken, the longest playing sticker holds its frame, then plays on from it`() =
        runTest {
            val stickers = stickers()
            val eight = eightLooping(stickers)

            val effect = effect(stickers)
            advanceTimeBy(EFFECT_MILLIS / 2)
            val held = eight[0].player.frame
            assertEquals(eight.drop(1), eight.filter { it.isPlaying() })
            assertTrue(effect.isPlaying())

            advanceTimeBy(EFFECT_MILLIS / 2 - FRAME_MILLIS)
            assertEquals(held, eight[0].player.frame)
            eight[0].shown.clear()
            advanceTimeBy(3 * FRAME_MILLIS)

            assertTrue(effect.job.isCompleted)
            assertEquals(held + 1, eight[0].shown.first())
            assertEquals(eight, eight.filter { it.isPlaying() })
            leave(eight, stickers)
        }

    @Test
    fun `each effect takes another sticker's place, and one that lent its own is asked last again`() =
        runTest {
            val stickers = stickers()
            val eight = eightLooping(stickers)

            repeat(2) { effect(stickers) }
            advanceTimeBy(EFFECT_MILLIS / 2)
            assertEquals(eight.drop(2), eight.filter { it.isPlaying() })
            advanceTimeBy(EFFECT_MILLIS)

            effect(stickers)
            advanceTimeBy(EFFECT_MILLIS / 2)
            assertEquals(eight - eight[2], eight.filter { it.isPlaying() })
            leave(eight, stickers)
        }

    @Test
    fun `the tapped emoji plays on while another can lend its place, and lends its own when it is the only one`() =
        runTest {
            val stickers = stickers()
            val eight = eightLooping(stickers)
            effect(stickers, over = eight[0].owner)
            advanceTimeBy(EFFECT_MILLIS / 2)
            assertEquals(eight - eight[1], eight.filter { it.isPlaying() })
            leave(eight, stickers)

            val single = stickers(places = 1)
            val tapped = looping(single, owner = "tapped")
            advanceTimeBy(EFFECT_MILLIS)
            val effect = effect(single, over = "tapped")
            advanceTimeBy(EFFECT_MILLIS / 2)
            assertTrue(effect.isPlaying())
            assertFalse(tapped.isPlaying())
            tapped.job.cancel()
        }

    @Test
    fun `the place goes back to the sticker that lent it, not to the next in line`() =
        runTest {
            val stickers = stickers(places = 1)
            val lender = looping(stickers)
            val waiting = looping(stickers)
            advanceTimeBy(EFFECT_MILLIS)

            effect(stickers)
            advanceTimeBy(2 * EFFECT_MILLIS)

            assertTrue(lender.isPlaying())
            assertTrue(waiting.shown.isEmpty())
            listOf(lender, waiting).forEach { it.job.cancel() }
        }

    @Test
    fun `the place goes to the next in line when the sticker that lent it left the screen or the chat`() =
        runTest {
            val leaves = listOf<(Showing) -> Unit>({ it.onScreen = false }, { it.job.cancel() })
            for (leave in leaves) {
                val stickers = stickers(places = 1)
                val lender = looping(stickers)
                val waiting = looping(stickers)
                advanceTimeBy(EFFECT_MILLIS)

                effect(stickers)
                advanceTimeBy(EFFECT_MILLIS / 2)
                leave(lender)
                advanceTimeBy(FRAME_MILLIS)
                assertTrue(waiting.shown.isEmpty())
                advanceTimeBy(EFFECT_MILLIS)

                assertTrue(waiting.isPlaying())
                assertFalse(lender.isPlaying())
                listOf(lender, waiting).forEach { it.job.cancel() }
            }
        }

    @Test
    fun `an effect that cannot be drawn gives the place back at once, never started`() =
        runTest {
            val stickers = stickers(effect = Animation(EFFECT_FRAMES) { false })
            val eight = eightLooping(stickers)

            val effect = effect(stickers)
            advanceTimeBy(3 * FRAME_MILLIS)

            assertTrue(effect.job.isCompleted)
            assertEquals(0, effect.starts)
            assertEquals(eight, eight.filter { it.isPlaying() })
            leave(eight, stickers)
        }

    @Test
    fun `an effect whose file takes longer than two seconds never plays, and no sticker waits for it`() =
        runTest {
            val stickers = stickers()
            val eight = eightLooping(stickers)
            files.state.value = FileState.Downloading(downloadedSize = 1, size = 100, isActive = true)

            val effect = effect(stickers)
            advanceTimeBy(LOAD_MILLIS - FRAME_MILLIS)
            assertEquals(eight, eight.filter { it.isPlaying() })
            assertFalse(effect.job.isCompleted)
            advanceTimeBy(2 * FRAME_MILLIS)
            assertTrue(effect.job.isCompleted)

            files.state.value = FileState.Downloaded("effect.tgs", size = 100)
            advanceTimeBy(EFFECT_MILLIS)
            assertEquals(0, effect.starts)
            assertEquals(AnimatedStickers.MAX_EFFECTS, stickers.effects.availablePermits)
            leave(eight, stickers)
        }

    @Test
    fun `leaving the chat while an effect plays frees every place`() =
        runTest {
            val stickers = stickers()
            val eight = eightLooping(stickers)
            val effect = effect(stickers)
            advanceTimeBy(EFFECT_MILLIS / 2)

            effect.job.cancel()
            leave(eight, stickers)

            assertEquals(AnimatedStickers.MAX_EFFECTS, stickers.effects.availablePermits)
        }

    @Test
    fun `a fourth effect does not play, nor later, whether the three play or wait for their file`() =
        runTest {
            for (state in listOf(files.state.value, FileState.Downloading(1, size = 100, isActive = true))) {
                val stickers = stickers()
                files.state.value = state
                val three = List(3) { effect(stickers) }
                advanceTimeBy(FRAME_MILLIS)

                val fourth = effect(stickers)
                advanceTimeBy(FRAME_MILLIS)

                assertTrue(fourth.job.isCompleted)
                assertTrue(three.none { it.job.isCompleted })
                advanceTimeBy(LOAD_MILLIS + EFFECT_MILLIS)
                assertEquals(0, fourth.starts)
            }
        }

    @Test
    fun `power saving and a window without the focus end an effect, and none starts then`() =
        runTest {
            val window = Window()
            val stops = listOf<(Boolean) -> Unit>({ still.value = it }, { window.isWindowFocused = !it })
            for (stop in stops) {
                val stickers = stickers()
                val effect = effect(stickers, window = window)
                advanceTimeBy(EFFECT_MILLIS / 2)
                stop(true)
                advanceTimeBy(2 * FRAME_MILLIS)
                assertTrue(effect.job.isCompleted)

                val next = effect(stickers, window = window)
                advanceTimeBy(EFFECT_MILLIS)
                assertTrue(next.job.isCompleted)
                assertEquals(0, next.starts)
                stop(false)
            }
        }

    @Test
    fun `a sticker that rests plays once more when asked by its owner, one that plays is left alone`() =
        runTest {
            loop.value = false
            val stickers = stickers()
            val tapped = looping(stickers, owner = "tapped")
            val other = looping(stickers, owner = "other")
            // Still in its one turn: asked now, it does not play another after it.
            advanceTimeBy(LOOP_FRAMES * FRAME_MILLIS / 2)
            stickers.replay("tapped")
            advanceTimeBy(2 * LOOP_FRAMES * FRAME_MILLIS)
            val rested = tapped.shown.size
            advanceTimeBy(LOOP_FRAMES * FRAME_MILLIS)
            assertEquals(rested, tapped.shown.size)

            stickers.replay("tapped")
            advanceTimeBy(2 * LOOP_FRAMES * FRAME_MILLIS)

            val replayed = tapped.shown.drop(rested)
            assertEquals((1 until LOOP_FRAMES).toList(), replayed.takeWhile { it > 0 })
            assertEquals(rested, other.shown.size)
            assertEquals(AnimatedStickers.MAX_ANIMATING, stickers.slots.availablePermits)
            leave(listOf(tapped, other), stickers)
        }

    /** Eight looping stickers, which take all the places one after another. */
    private fun TestScope.eightLooping(stickers: AnimatedStickers): List<Showing> {
        val eight =
            List(AnimatedStickers.MAX_ANIMATING) { index ->
                looping(stickers, owner = index).also { advanceTimeBy(FRAME_MILLIS) }
            }
        advanceTimeBy(EFFECT_MILLIS)
        assertEquals(0, stickers.slots.availablePermits)
        return eight
    }

    /** The chat closes; every place must then be free. */
    private fun TestScope.leave(
        stickers: List<Showing>,
        player: AnimatedStickers,
    ) {
        stickers.forEach { it.job.cancel() }
        advanceTimeBy(2 * EFFECT_MILLIS)
        assertEquals(AnimatedStickers.MAX_ANIMATING, player.slots.availablePermits)
    }

    private fun TestScope.stickers(
        places: Int = AnimatedStickers.MAX_ANIMATING,
        effect: StickerAnimation = Animation(EFFECT_FRAMES),
    ) = AnimatedStickers(
        files,
        decoder = { effect },
        renderDispatcher = Dispatchers.Unconfined,
        maxAnimating = places,
        still = still,
        loop = loop,
        timeSource = testTimeSource,
    )

    private fun TestScope.looping(
        stickers: AnimatedStickers,
        owner: Any? = null,
    ): Showing {
        val showing = Showing(this, owner)
        // Drawn apart from the effects' frames.
        val animation = Animation(LOOP_FRAMES) { true }
        showing.player =
            StickerPlayer(stickers, animation, SIDE, SIDE, showing.draws, owner) {
                showing.shown += showing.player.frame
                showing.drawIfOnScreen()
            }
        showing.job = launch { showing.player.playOnScreen(FocusedWindow, showing::drawIfOnScreen) }
        return showing
    }

    private fun TestScope.effect(
        stickers: AnimatedStickers,
        over: Any? = null,
        size: IntSize = IntSize(SIDE, SIDE),
        window: WindowInfo = FocusedWindow,
    ): Showing {
        val showing = Showing(this, over)
        val player =
            StickerEffectPlayer(stickers, FILE_ID, over, showing.draws) {
                showing.shown += showing.shown.size
                showing.drawIfOnScreen()
            }
        showing.job = launch { player.play(size, window) { showing.starts++ } }
        return showing
    }

    /** A sticker or an effect in a chat: drawn whenever it shows a frame or asks for a draw, while on screen. */
    private class Showing(
        private val scope: TestScope,
        val owner: Any?,
    ) {
        lateinit var player: StickerPlayer
        lateinit var job: Job
        val draws = MutableStateFlow(0L)
        val shown = mutableListOf<Int>()
        var starts = 0
        var onScreen = true
        private var drawnAt = -1L

        fun drawIfOnScreen() {
            if (!onScreen) return
            draws.value++
            drawnAt = scope.testScheduler.currentTime
        }

        /** It showed a frame in the last few frames' time. */
        fun isPlaying() = shown.isNotEmpty() && scope.testScheduler.currentTime - drawnAt <= 2 * FRAME_MILLIS
    }

    /** An animation of [frameCount] frames at 30 frames per second; [draw] says whether a frame can be drawn. */
    private inner class Animation(
        override val frameCount: Int,
        private val draw: (Int) -> Boolean = { frame -> drawn.add(frame) },
    ) : StickerAnimation {
        override val frameRate = 30f
        override val byteCount = 1

        override fun newRenderer() =
            StickerFrameRenderer { frame: Int, bitmap: Bitmap ->
                sides += IntSize(bitmap.width, bitmap.height)
                draw(frame)
            }
    }

    private class Window : WindowInfo {
        override var isWindowFocused = true
    }

    private object FocusedWindow : WindowInfo {
        override val isWindowFocused = true
    }

    private companion object {
        const val FILE_ID = 7
        const val SIDE = 8
        const val FRAME_MILLIS = 34L
        const val EFFECT_FRAMES = 30

        /** [EFFECT_FRAMES] at 30 frames per second. */
        const val EFFECT_MILLIS = 1_000L

        /** Ten seconds: a frame number says how long a sticker played. */
        const val LOOP_FRAMES = 300
        const val LOAD_MILLIS = 2_000L
    }
}
