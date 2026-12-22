package dev.kyralabs.pingogram.core.ui.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [FrameShareSlices] on a clock the test moves: a slice is half a frame, counted from the moment it starts. */
class FrameShareSlicesTest {
    private var now = START
    private var frame = FRAME
    private val slices = FrameShareSlices(frameNanos = { frame }, nanoTime = { now })

    @Test
    fun `a slice does not pause before half a frame has passed and pauses from that instant`() {
        val pause = slices.slice()

        assertFalse("paused at the start", pause.shouldPause())
        now = START + FRAME / 2 - 1
        assertFalse("paused a nanosecond early", pause.shouldPause())
        now = START + FRAME / 2
        assertTrue("not paused at half a frame", pause.shouldPause())
        now = START + FRAME
        assertTrue("not paused after half a frame", pause.shouldPause())
    }

    @Test
    fun `each slice starts its own deadline when it is asked for`() {
        val first = slices.slice()
        now = START + FRAME
        val second = slices.slice()

        assertTrue("the first slice's deadline has passed", first.shouldPause())
        assertFalse("the second slice took the first's deadline", second.shouldPause())
        now += FRAME / 2 - 1
        assertFalse("the second slice paused early", second.shouldPause())
        now += 1
        assertTrue("the second slice did not pause half a frame after its start", second.shouldPause())
    }

    @Test
    fun `the frame length is read when a slice starts`() {
        val sixty = slices.slice()
        frame = FRAME / 2
        val oneTwenty = slices.slice()

        now = START + FRAME / 4
        assertTrue("the slice of the shorter frame is still running", oneTwenty.shouldPause())
        assertFalse("the first slice's deadline moved with the frame length", sixty.shouldPause())
        now = START + FRAME / 2
        assertTrue("the first slice did not end at half of its frame", sixty.shouldPause())
    }

    private companion object {
        const val START = 5_000_000_000L

        /** 60 Hz. */
        const val FRAME = 16_666_666L
    }
}
