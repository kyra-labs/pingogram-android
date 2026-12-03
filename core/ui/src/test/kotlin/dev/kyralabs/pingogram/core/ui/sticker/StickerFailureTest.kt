package dev.kyralabs.pingogram.core.ui.sticker

import android.graphics.Bitmap
import androidx.compose.ui.platform.WindowInfo
import dev.kyralabs.pingogram.core.domain.model.FileState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What [AnimatedStickers] does with a sticker file its renderer throws on or cannot draw: it never crashes. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StickerFailureTest {
    private val files = FakeStickerFiles().apply { state.value = FileState.Downloaded("sticker.webm", size = 100) }
    private var decodes = 0

    @Test
    fun `keeps the still of a sticker whose renderer throws, and does not try that file again until cleared`() =
        runTest {
            val stickers = stickers(FakeAnimation { throw ArrayIndexOutOfBoundsException("length=38400; index=38400") })
            val animation = checkNotNull(stickers.animation(FILE_ID))

            assertNull(stickers.firstFrame(FILE_ID, animation, SIZE, SIZE))

            assertNull(stickers.animation(FILE_ID))
            assertEquals(1, decodes)
            stickers.clear()
            assertNotNull(stickers.animation(FILE_ID))
            assertEquals(2, decodes)
        }

    @Test
    fun `does not try again a file whose frames do not fit their size`() =
        runTest {
            val stickers = stickers(FakeAnimation(problem = "declared 512×512, decoded 480×320") { false })
            val animation = checkNotNull(stickers.animation(FILE_ID))

            assertNull(stickers.firstFrame(FILE_ID, animation, SIZE, SIZE))

            assertNull(stickers.animation(FILE_ID))
        }

    @Test
    fun `tries again a sticker not drawn for a passing reason, such as no decoder free`() =
        runTest {
            var drawn = false
            val stickers = stickers(FakeAnimation { drawn })
            val animation = checkNotNull(stickers.animation(FILE_ID))

            assertNull(stickers.firstFrame(FILE_ID, animation, SIZE, SIZE))
            drawn = true

            assertNotNull(stickers.firstFrame(FILE_ID, checkNotNull(stickers.animation(FILE_ID)), SIZE, SIZE))
        }

    @Test
    fun `keeps the frame it showed when its renderer throws while playing`() =
        runTest {
            val animation = FakeAnimation { frame -> if (frame >= THROWS_FROM) error("broken frame $frame") else true }
            val stickers = stickers(animation)
            val draws = MutableStateFlow(0L)
            var shown = 0
            val player =
                StickerPlayer(stickers, FILE_ID, checkNotNull(stickers.animation(FILE_ID)), SIZE, SIZE, draws) {
                    shown++
                    draws.value++
                }

            val job = launch { player.playOnScreen(FocusedWindow) { draws.value++ } }
            advanceTimeBy(PLAY_MILLIS)

            // Frames 1 and 2: frame 0 is the frame cache's, shown before it plays.
            assertEquals(THROWS_FROM - 1, shown)
            assertTrue(job.isActive)
            assertNull(stickers.animation(FILE_ID))
            job.cancel()
        }

    private fun TestScope.stickers(animation: StickerAnimation) =
        AnimatedStickers(
            files,
            decoder = {
                decodes++
                animation
            },
            renderDispatcher = Dispatchers.Unconfined,
            timeSource = testTimeSource,
            videoDispatcher = Dispatchers.Unconfined,
        )

    /** A video sticker whose renderers [draw] each frame, saying [problem] when one is not drawn. */
    private class FakeAnimation(
        private val problem: String? = null,
        private val draw: (frame: Int) -> Boolean,
    ) : StickerAnimation {
        override val frameCount = 300
        override val frameRate = 30f
        override val byteCount = 1
        override val isVideo = true

        override fun newRenderer() =
            object : StickerFrameRenderer {
                override var problem: String? = null

                override fun render(
                    frame: Int,
                    bitmap: Bitmap,
                ): Boolean = draw(frame).also { problem = if (it) null else this@FakeAnimation.problem }
            }
    }

    private object FocusedWindow : WindowInfo {
        override val isWindowFocused = true
    }

    private companion object {
        const val FILE_ID = 9
        const val SIZE = 8
        const val PLAY_MILLIS = 500L
        const val THROWS_FROM = 3
    }
}
