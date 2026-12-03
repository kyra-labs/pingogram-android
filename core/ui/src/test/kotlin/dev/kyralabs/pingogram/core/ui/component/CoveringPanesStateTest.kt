package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.snap
import androidx.compose.runtime.MonotonicFrameClock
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
        state.cancelBack()

        assertNull(beforeStart)
        assertEquals(1f, seeked)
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

    /** Runs every animation frame at once: snapped animations need a frame clock, not real frames. */
    private object ImmediateFrames : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R = onFrame(0L)
    }
}
