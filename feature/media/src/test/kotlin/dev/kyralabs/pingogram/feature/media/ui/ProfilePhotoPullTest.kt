package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightHold
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The pull that closes the viewer of a user's profile photos ([ProfilePhotoPull]): how the photo follows the finger,
 * what size, roundness and scrim it has on the way, when it closes, and how it springs back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfilePhotoPullTest {
    private val pull = ProfilePhotoPull()
    private var touch = Offset(120f, -200f)

    private fun move(delta: Offset) {
        touch += delta
        pull.follow(touch, delta, HEIGHT)
    }

    /** Where on the photo the finger is, from the photo's centre and in its own size. */
    private fun underFinger() = (touch - pull.offset) / pull.scale

    private fun assertSamePoint(
        expected: Offset,
        actual: Offset,
    ) = assertEquals(0f, (expected - actual).getDistance(), DELTA, "$actual instead of $expected")

    @Test
    fun `the point under the finger stays under it, whichever way the photo is pulled`() {
        val taken = touch

        listOf(Offset(0f, 90f), Offset(70f, 40f), Offset(-190f, 10f), Offset(-30f, -400f), Offset(5f, 5f)).forEach {
            move(it)
            assertSamePoint(taken, underFinger())
        }
    }

    @Test
    fun `the photo gets smaller and rounder with the pull, up to a limit, and aside counts half`() {
        assertEquals(1f, pull.scale)
        move(Offset(0f, 0.145f * HEIGHT))
        assertEquals(0.83f, pull.scale, SHARE_DELTA)
        assertEquals(0.31f, pull.roundness(MediaFlightPlace.ProfileHeader), SHARE_DELTA)
        assertEquals(0.21f, pull.roundness(MediaFlightPlace.ProfileCarousel), SHARE_DELTA)
        assertEquals(0f, pull.roundness(MediaFlightPlace.Message))

        move(Offset(0.29f * HEIGHT, -0.145f * HEIGHT))
        assertEquals(0.83f, pull.scale, SHARE_DELTA)

        move(Offset(0f, 0.6f * HEIGHT))
        assertEquals(0.66f, pull.scale, SHARE_DELTA)
        assertEquals(0.62f, pull.roundness(MediaFlightPlace.ProfileHeader), SHARE_DELTA)
        assertEquals(0.42f, pull.roundness(MediaFlightPlace.ProfileCarousel), SHARE_DELTA)
    }

    @Test
    fun `the scrim goes with the way up or down alone, and is gone at 42 percent of the page`() {
        move(Offset(0.4f * HEIGHT, 0f))
        assertEquals(0f, pull.fraction)

        move(Offset(0f, -0.21f * HEIGHT))
        assertEquals(0.5f, pull.fraction, SHARE_DELTA)
        move(Offset(0f, -0.21f * HEIGHT))
        assertEquals(1f, pull.fraction, SHARE_DELTA)
        move(Offset(0f, -0.21f * HEIGHT))
        assertEquals(1f, pull.fraction)
    }

    @Test
    fun `it closes past 13 percent of the page up or down, and never for a pull aside`() {
        move(Offset(0f, 0.12f * HEIGHT))
        assertFalse(pull.closesAt(Offset.Zero))
        move(Offset(0f, 0.02f * HEIGHT))
        assertTrue(pull.closesAt(Offset.Zero))

        move(Offset(0f, -0.28f * HEIGHT))
        assertTrue(pull.closesAt(Offset.Zero))

        move(Offset(0.5f * HEIGHT, 0.12f * HEIGHT))
        assertFalse(pull.closesAt(Offset.Zero))
    }

    @Test
    fun `a fling closes it by its speed up or down alone, and only the way of the pull`() {
        move(Offset(0f, 0.05f * HEIGHT))

        assertTrue(pull.closesAt(Offset(0f, 1.2f * HEIGHT)))
        assertTrue(pull.closesAt(Offset(-4f * HEIGHT, 1.2f * HEIGHT)))
        assertFalse(pull.closesAt(Offset(0f, HEIGHT)))
        assertFalse(pull.closesAt(Offset(4f * HEIGHT, HEIGHT)))
        assertFalse(pull.closesAt(Offset(0f, -1.2f * HEIGHT)))
    }

    @Test
    fun `it springs back past the page's place, at the finger's speed, to exactly where it was`() =
        runTest(UnconfinedTestDispatcher()) {
            move(Offset(60f, 0.1f * HEIGHT))
            val offsets = mutableListOf(pull.offset)
            val clock = BroadcastFrameClock()

            val settling = launch(clock) { pull.settle(Offset(0f, 800f), SPRING) { offsets += pull.offset } }
            var time = 0L
            while (settling.isActive) clock.sendFrame(FRAME_NANOS * time++)

            assertTrue(offsets.maxOf { it.y } > offsets.first().y + 1f, "the finger's speed is lost")
            assertTrue(offsets.minOf { it.y } < -1f, "no bounce")
            assertEquals(Offset.Zero, pull.offset)
            assertEquals(1f, pull.scale)
            assertEquals(0f, pull.fraction)
        }

    @Test
    fun `a finger takes a photo that springs back where it is, without a jump`() =
        runTest(UnconfinedTestDispatcher()) {
            move(Offset(60f, 0.12f * HEIGHT))
            val clock = BroadcastFrameClock()
            val settling = launch(clock) { pull.settle(Offset.Zero, SPRING) {} }
            repeat(FRAMES_BEFORE_TAKEN) { clock.sendFrame(FRAME_NANOS * it) }
            settling.cancel()
            val before = pull.offset
            val size = pull.scale
            assertTrue(size < 1f)

            touch = Offset(-150f, 90f)
            move(Offset.Zero)

            assertSamePoint(before, pull.offset)
            assertEquals(size, pull.scale)
            val taken = underFinger()
            move(Offset(-40f, 130f))
            assertSamePoint(taken, underFinger())
        }

    private fun flown(place: MediaFlightPlace): Pair<MediaFlight, DismissState> {
        val flight = MediaFlight().apply { away = MediaFlightKey(chatId = 5L, mediaId = 1L, place) }
        val state = DismissState()
        state.photoPull = pull
        state.flight = DismissFlight(flight, HEIGHT, backShift = 20f)
        return flight to state
    }

    @Test
    fun `the flight holds the photo as the finger has it, and closes with all of the finger's velocity`() {
        val (flight, state) = flown(MediaFlightPlace.ProfileCarousel)
        var closed = 0

        state.onPulled(touch, Offset(80f, 0.2f * HEIGHT), HEIGHT)

        val held = flight.hold
        assertEquals(pull.offset, held.offset)
        assertEquals(pull.scale, held.scale)
        assertEquals(1f - pull.fraction, held.scrim)
        state.onPullStopped(Offset(300f, -200f), snap(), TestScope()) { closed++ }
        assertEquals(held.copy(velocity = Offset(300f, -200f)), flight.hold)
        state.onPulled(touch, Offset(0f, 50f), HEIGHT)
        state.onPullStopped(Offset.Zero, snap(), TestScope()) { closed++ }
        assertEquals(held.offset, flight.hold.offset)
        assertEquals(1, closed)
    }

    @Test
    fun `the finger feels the line where letting go closes a photo, and a pull that a second finger ended is over`() =
        runTest(UnconfinedTestDispatcher()) {
            val haptics = RecordingHaptics()
            val state = DismissState(haptics).also { it.photoPull = pull }

            fun pullBy(heights: Float) = state.onPulled(touch, Offset(0f, heights * HEIGHT), HEIGHT)
            state.onDragStarted()
            pullBy(0.12f)
            assertEquals(emptyList<Any>(), haptics.played)
            pullBy(0.02f)
            assertEquals(listOf(AppHapticEffect.Threshold), haptics.played)

            // The photo springs back, whatever its place, and the next pull starts before the line again.
            val clock = BroadcastFrameClock()
            val settling = launch(clock) { state.onPullStopped(Offset.Zero, SPRING, this, mayClose = false) {} }
            var time = 0L
            while (settling.isActive) clock.sendFrame(FRAME_NANOS * time++)
            state.onDragStarted()
            pullBy(0.05f)
            assertEquals(1, haptics.played.size)
        }

    @Test
    fun `a photo whose place is not on the screen keeps its corners`() {
        val (flight, state) = flown(MediaFlightPlace.ProfileHeader)

        state.onPulled(touch, Offset(0f, 0.2f * HEIGHT), HEIGHT)

        assertTrue(pull.roundness(MediaFlightPlace.ProfileHeader) > 0f)
        assertEquals(0f, flight.hold.roundness)
    }

    @Test
    fun `without a flight nothing is held, and the content has the pull`() {
        val state = DismissState().also { it.photoPull = pull }

        state.onPulled(touch, Offset(30f, 0.1f * HEIGHT), HEIGHT)

        assertEquals(pull.offset, state.dragged)
        assertEquals(pull.scale, state.draggedScale)
        assertEquals(pull.fraction, state.fraction(HEIGHT))
        assertEquals(MediaFlightHold.None, MediaFlight().hold)
    }

    private companion object {
        const val HEIGHT = 1_000f
        const val DELTA = 0.01f
        const val SHARE_DELTA = 0.001f
        const val FRAME_NANOS = 16_666_667L
        const val FRAMES_BEFORE_TAKEN = 5
        val SPRING = spring<Offset>(dampingRatio = 0.7f, stiffness = 380f)
    }
}
