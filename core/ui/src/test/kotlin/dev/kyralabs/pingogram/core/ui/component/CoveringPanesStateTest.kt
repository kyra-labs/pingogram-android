package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.MonotonicFrameClock
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [CoveringPanesState]: when the layer below costs nothing, and how a back gesture moves it. */
class CoveringPanesStateTest {
    private val state = CoveringPanesState()

    /** Each frame's progress while the cover leaves ([leaveAt120Hz]). */
    private val frames = mutableListOf<Float>()

    private fun animate(block: suspend CoveringPanesState.() -> Unit) =
        runTest { withContext(ImmediateFrames) { state.block() } }

    @Test
    fun `covers fully only once in, and stops as Back starts`() {
        val before = state.coversFully

        animate { cover(snap()) }
        val covered = state.coversFully
        state.startBack()

        assertFalse(before)
        assertTrue(covered)
        assertFalse(state.coversFully)
    }

    @Test
    fun `a gesture is followed only once Back started, and a cancel covers fully again`() {
        animate { cover(snap()) }

        state.seekBack(0.5f)
        val beforeStart = state.backProgress
        state.startBack()
        state.seekBack(2f)
        val seeked = state.backProgress
        animate { cancelBack(snap()) }

        assertNull(beforeStart)
        assertEquals(1f, seeked)
        assertTrue(state.coversFully)
    }

    @Test
    fun `a cancelled gesture returns the cover to in on the spring, not in one frame`() {
        animate { cover(snap()) }
        state.startBack()
        state.seekBack(RELEASED)
        val returning = mutableListOf<Float?>()

        runTest {
            val clock = FramesAt120Hz { returning += state.backProgress }
            withContext(clock) { state.cancelBack(ExpressiveMotionScheme.defaultSpatialSpec()) }
        }

        assertTrue(returning.size > MIN_RETURN_FRAMES, "returned in ${returning.size} frames: $returning")
        assertTrue(returning.first()!! > RELEASED / 2, "jumped from $RELEASED: $returning")
        assertTrue(returning.all { it != null && it in 0f..RELEASED }, "left the way back: $returning")
        assertNull(state.backProgress)
        assertTrue(state.coversFully)
    }

    @Test
    fun `leaving after a gesture starts from where it was released, and by the button from the start`() {
        animate { cover(snap()) }
        state.startBack()
        state.seekBack(0.3f)

        animate { uncover(snap()) }
        val released = state.releasedAt
        animate { cover(snap()) }
        animate { uncover(snap()) }

        assertEquals(0.3f, released)
        assertEquals(0f, state.releasedAt)
        assertFalse(state.isCovering)
        assertFalse(state.leavesByGesture)
    }

    @Test
    fun `leaving by the button ends the frame the cover is gone, without the spring's overshoot`() {
        animate { cover(snap()) }
        leaveAt120Hz(ExpressiveMotionScheme.defaultSpatialSpec())

        // The cover's alpha is its progress, so it is gone at 0; the spring's overshoot would only run frames on.
        assertEquals(0f, frames.last())
        assertTrue(frames.dropLast(1).all { it > 0f }, "progress reached 0 before the way out ended: $frames")
        assertTrue(state.hasLeft)
    }

    @Test
    fun `leaving after a gesture ends where its spring settles, never below 0`() {
        animate { cover(snap()) }
        state.startBack()
        state.seekBack(0.4f)
        leaveAt120Hz(ExpressiveMotionScheme.slowEffectsSpec())

        assertEquals(0f, frames.last())
        assertTrue(frames.all { it >= 0f })
        assertTrue(state.hasLeft)
    }

    @Test
    fun `by the button, the cover has a layer from Back's first frame, while the list below stays at 0`() {
        animate { cover(snap()) }
        val covering = state.coverAlpha()
        leaveAt120Hz(ExpressiveMotionScheme.defaultSpatialSpec())

        assertEquals(1f, covering)
        // Back's first frame: the cover drawn into its own layer (alpha under 1), the list not drawn at all.
        assertEquals(1f, frames.first())
        assertEquals(LEAVING_ALPHA, coverAlphas.first())
        assertTrue(LEAVING_ALPHA < 1f && LEAVING_ALPHA > 1f - 1f / 255)
        assertEquals(0f, 1f - belowShifts.first())
        // The next frame draws the list's layer for the first time, the cover's being drawn already.
        assertTrue(1f - belowShifts[1] > 0f, "the list not drawn in Back's second frame")
        assertTrue(coverAlphas.all { it <= LEAVING_ALPHA }, "the cover lost its layer on the way out: $coverAlphas")
        assertEquals(0f, coverAlphas.last())
    }

    @Test
    fun `a back gesture keeps the cover opaque, and the list below stays in place`() {
        animate { cover(snap()) }
        state.startBack()
        state.seekBack(0.4f)
        val seeking = state.coverAlpha()
        val belowWhileSeeking = state.belowShift()

        assertEquals(1f, seeking)
        assertEquals(0f, belowWhileSeeking)
    }

    @Test
    fun `by the button, the cover's animations hold from Back's first frame, the list's until the last frame`() {
        animate { cover(snap()) }
        val covered = state.holdsBelow
        leaveAt120Hz(ExpressiveMotionScheme.defaultSpatialSpec())

        assertTrue(covered)
        // Held in each frame the list fades in on its layer, so nothing in it renders that layer again; they go on in
        // the last one, where the cover is gone and the list is in.
        assertTrue(belowHelds.dropLast(1).all { it }, "the list's animations went on before the end: $belowHelds")
        assertFalse(belowHelds.last())
        assertTrue(coverHelds.all { it }, "the cover's animations went on after Back: $coverHelds")
        assertEquals(0f, frames.last())
        assertTrue(state.hasLeft)
    }

    @Test
    fun `with a back gesture, the list's animations are not held, and the cover's hold only once it has left`() {
        animate { cover(snap()) }
        state.startBack()
        state.seekBack(0.4f)
        val seeking = state.holdsBelow
        leaveAt120Hz(ExpressiveMotionScheme.slowEffectsSpec())

        assertFalse(seeking)
        assertTrue(belowHelds.none { it }, "the list's animations held after a gesture: $belowHelds")
        assertTrue(coverHelds.dropLast(1).none { it }, "the cover's held before it left: $coverHelds")
        assertTrue(coverHelds.last())
    }

    @Test
    fun `the list's animations hold in each frame of the way in, and on once it is covered fully`() {
        val before = state.holdsBelow
        val held = mutableListOf<Boolean>()
        runTest { withContext(FramesAt120Hz { held += state.holdsBelow }) { state.cover(ENTER) } }

        assertFalse(before)
        assertTrue(held.size > 1 && held.all { it }, "the list's animations went on while the cover came in: $held")
        assertTrue(state.coversFully && state.holdsBelow)
    }

    @Test
    fun `the cover is entering in each frame of its way in, not once settled, and never on its way out`() {
        val before = state.isEntering
        val entering = mutableListOf<Boolean>()
        runTest { withContext(FramesAt120Hz { entering += state.isEntering }) { state.cover(ENTER) } }
        val settled = state.isEntering
        leaveAt120Hz(ExpressiveMotionScheme.defaultSpatialSpec())

        assertFalse(before)
        assertTrue(entering.size > 1 && entering.all { it }, "not entering while it came in: $entering")
        assertFalse(settled)
        assertTrue(enterings.none { it }, "entering on its way out: $enterings")
    }

    @Test
    fun `the cover is arriving until it is in, and not for what takes its place there`() {
        val before = state.isArriving
        val arriving = mutableListOf<Boolean>()
        runTest { withContext(FramesAt120Hz { arriving += state.isArriving }) { state.cover(ENTER) } }
        val settled = state.isArriving
        val replacing = mutableListOf<Boolean>()
        runTest { withContext(FramesAt120Hz { replacing += state.isArriving }) { state.cover(ENTER) } }

        assertFalse(before)
        assertTrue(arriving.size > 1 && arriving.all { it }, "not arriving while it came in: $arriving")
        assertFalse(settled)
        assertTrue(replacing.none { it }, "arriving though in already: $replacing")
    }

    /** Takes the cover away on [spec], one frame every 1/120 s as on the S24, keeping each frame's values. */
    private fun leaveAt120Hz(spec: AnimationSpec<Float>) =
        runTest {
            val clock =
                FramesAt120Hz {
                    frames += state.progress.value
                    coverAlphas += state.coverAlpha()
                    belowShifts += state.belowShift()
                    belowHelds += state.holdsBelow
                    coverHelds += state.holdsCover
                    enterings += state.isEntering
                }
            withContext(clock) { state.uncover(spec) }
        }

    private val coverAlphas = mutableListOf<Float>()
    private val belowShifts = mutableListOf<Float>()
    private val belowHelds = mutableListOf<Boolean>()
    private val coverHelds = mutableListOf<Boolean>()
    private val enterings = mutableListOf<Boolean>()

    /** A 120 Hz display's frames, one after another, calling [afterFrame] once each frame has run. */
    private class FramesAt120Hz(
        private val afterFrame: () -> Unit,
    ) : MonotonicFrameClock {
        private var time = 0L

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            time += FRAME_NANOS
            return onFrame(time).also { afterFrame() }
        }

        private companion object {
            const val FRAME_NANOS = 1_000_000_000L / 120
        }
    }

    private companion object {
        /** The way in the chat list's tap uses: the default spatial spring. */
        val ENTER = ExpressiveMotionScheme.defaultSpatialSpec<Float>()

        /** Where a cancelled gesture let go. */
        const val RELEASED = 0.4f

        /** Fewer than a spring's way back takes at 120 Hz: a return in fewer is a jump. */
        const val MIN_RETURN_FRAMES = 10
    }

    /** Runs every animation frame at once: snapped animations need a frame clock, not real frames. */
    private object ImmediateFrames : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R = onFrame(0L)
    }
}
