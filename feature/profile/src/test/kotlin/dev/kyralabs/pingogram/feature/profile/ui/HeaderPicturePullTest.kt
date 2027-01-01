package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.PullHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What [HeaderPicturePull] takes of a page's scrolls, and where it goes when it is let go. */
class HeaderPicturePullTest {
    private var isAtTop = true
    private var hasPicture = true
    private var room: HeaderPictureRoom? = HeaderPictureRoom(way = WAY)
    private val haptics = RecordingHaptics()
    private val pull =
        HeaderPicturePull(
            CoroutineScope(Dispatchers.Unconfined),
            FLING,
            PullHaptics(haptics, step = 10f),
        ) { isAtTop }.also {
            it.measureRoom = { room }
            it.hasPicture = { hasPicture }
        }

    @Test
    fun `it follows the finger one to one, and 30 percent of its way past the full width`() {
        pull.touch()

        assertEquals(200f, drag(200f), 0f)
        assertEquals(200f, pull.distance, 0f)
        assertEquals(0.5f, pull.progress, 0f)
        assertTrue(pull.isLifted)

        assertEquals(300f, drag(300f), 0f)
        assertEquals(WAY + 30f, pull.distance, 0f)

        // The way back starts at once, without the finger making up for what was resisted.
        drag(-50f)
        assertEquals(WAY + 15f, pull.distance, 0f)
    }

    @Test
    fun `the way up takes the picture back first, and leaves the rest to the page`() {
        pull.touch()
        drag(100f)

        assertEquals(-100f, drag(-160f), 0f)

        assertAtRest()
        assertEquals(0f, drag(-10f), 0f)
    }

    @Test
    fun `at rest it opens from 40 percent of the way on`() {
        assertEquals(0f, letGoAt(WAY * 0.39f), 0f)
        assertEquals(WAY.toFloat(), letGoAt(WAY * 0.41f), 0f)
    }

    @Test
    fun `the finger feels the pull, and the line from which letting go opens it`() {
        pull.touch()
        drag(WAY * 0.2f)
        drag(WAY * 0.25f)
        assertEquals(listOf(AppHapticEffect.Pull(0.5f), AppHapticEffect.Threshold), haptics.played)

        drag(WAY * 0.3f)
        drag(-WAY * 0.5f)
        assertEquals(2, haptics.played.size)

        // Neither its way back, nor a finger on the open picture that takes it nowhere.
        pull.leave()
        fling(0f)
        assertEquals(WAY.toFloat(), letGoAt(WAY * 0.9f), 0f)
        val felt = haptics.played.size
        pull.touch()
        drag(-WAY * 0.1f)
        assertEquals(felt, haptics.played.size)
    }

    @Test
    fun `faster than a fling the direction decides`() {
        assertEquals(WAY.toFloat(), letGoAt(WAY * 0.1f, FLING + 1f), 0f)
        assertEquals(0f, letGoAt(WAY * 0.9f, -FLING - 1f), 0f)
        assertEquals(WAY.toFloat(), letGoAt(WAY * 0.9f, -FLING + 1f), 0f)
    }

    @Test
    fun `only a finger that came down at the top pulls it, and only itself`() {
        isAtTop = false
        pull.touch()
        isAtTop = true
        drag(100f)
        assertAtRest()

        pull.leave()
        pull.touch()
        drag(100f, NestedScrollSource.SideEffect)
        assertAtRest()

        pull.leave()
        drag(100f)
        assertAtRest()
    }

    @Test
    fun `without a picture or room for it nothing is pulled`() {
        hasPicture = false
        pull.touch()
        drag(100f)
        assertAtRest()

        hasPicture = true
        room = null
        pull.touch()
        drag(100f)
        assertAtRest()
    }

    @Test
    fun `dropped it is at rest at once, also under the finger`() {
        pull.touch()
        drag(100f)

        pull.drop()

        assertAtRest()
        assertEquals(Velocity.Zero, fling(FLING * 2))
        assertAtRest()
    }

    /** Pulls it from rest to [distance] and lets go at [speed]; returns where it goes. */
    private fun letGoAt(
        distance: Float,
        speed: Float = 0f,
    ): Float {
        pull.drop()
        pull.touch()
        drag(distance)
        pull.leave()
        fling(speed)
        return pull.distance
    }

    private fun fling(speed: Float): Velocity {
        var taken = Velocity.Zero
        runTest { taken = pull.onPreFling(Velocity(0f, speed)) }
        return taken
    }

    /** A scroll by [pixels] on a page that is at its top; returns what of it the pull takes. */
    private fun drag(
        pixels: Float,
        source: NestedScrollSource = NestedScrollSource.UserInput,
    ): Float {
        val way = Offset(0f, pixels)
        val before = pull.onPreScroll(way, source)
        return (before + pull.onPostScroll(before, way - before, source)).y
    }

    private fun assertAtRest() {
        assertEquals(0f, pull.distance, 0f)
        assertFalse(pull.isLifted)
    }

    private companion object {
        const val WAY = 400
        const val FLING = 1_000f
    }
}
