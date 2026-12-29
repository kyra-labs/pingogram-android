package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.MutableRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * How a profile picture lands: a throw across its way swings it out in a bow and back, no throw and no window makes it
 * much smaller than its home as it bounces, and its place stays empty until it rests.
 */
class ProfilePictureLandingTest {
    private val flight = MediaFlight()
    private val specs =
        MediaFlightSpecs(
            spatial = ExpressiveMotionScheme.defaultSpatialSpec(),
            scrimIn = ExpressiveMotionScheme.defaultEffectsSpec(),
            scrimOut = ExpressiveMotionScheme.fastEffectsSpec(),
            profile = ExpressiveMotionScheme.profilePictureSpec(),
        )
    private val into = MediaFlightFrame()
    private var home = HEADER
    private var viewer = PHONE
    private val frames = mutableListOf<Rect>()
    private val landings = mutableListOf<Boolean>()

    @Test
    fun `without a throw it goes straight home, a little past it and back`() {
        close(Offset.Zero)

        assertEquals(0f, frames.maxOf { abs(it.center.x - home.picture.center.x) }, DELTA)
        assertTrue(frames.minOf { it.center.y } < home.picture.center.y, "no bounce")
        assertHome()
    }

    @Test
    fun `a throw to the side swings it out that way and back home`() {
        close(Offset(SIDEWAYS, 0f))

        assertTrue(frames.maxOf { it.center.x } > home.picture.center.x + BOW, "no bow: $frames")
        assertHome()
    }

    @Test
    fun `a throw away from home swings it out before it turns`() {
        close(Offset(0f, SIDEWAYS))

        assertTrue(frames.maxOf { it.center.y } > viewer.picture.center.y + 1f, "it turned at once: $frames")
        assertHome()
    }

    @Test
    fun `a message's media takes no throw to the side`() {
        close(Offset(SIDEWAYS, 0f), MediaFlightPlace.Message)

        assertEquals(0f, frames.maxOf { abs(it.center.x - home.picture.center.x) }, DELTA)
    }

    @Test
    fun `the hardest throw leaves it two thirds of its home's size`() {
        close(Offset(-HARD, -HARD))

        assertTrue(narrowest() >= LEAST_LANDING_SIZE * home.picture.width - DELTA, "only ${narrowest()} px wide")
        assertHome()
    }

    @Test
    fun `on a large window it keeps two thirds of a small home's size without a throw, and still bounces`() {
        home = MediaFlightEnd(Rect(300f, 500f, 339f, 539f))
        viewer = MediaFlightEnd(Rect(0f, 700f, 840f, 1540f))

        close(Offset.Zero)

        assertEquals(LEAST_LANDING_SIZE * home.picture.width, narrowest(), DELTA)
        assertTrue(frames.minOf { it.center.y } < home.picture.center.y - 1f, "the place stopped too")
        assertHome()
    }

    @Test
    fun `the larger the picture beside its home, the less of a throw is taken`() {
        val spring = specs.profile as SpringSpec<Float>
        val sizes = listOf(1, 2, 4, 8, 16).map { it * home.picture.width }
        val most = sizes.map { maxProfileThrow(spring, home, MediaFlightEnd(Rect(0f, 0f, it, it))) }

        assertEquals(maxThrow(spring), most.first(), DELTA)
        assertEquals(most.sortedDescending(), most)
        assertEquals(0f, most.last())
    }

    @Test
    fun `a spec that is no spring has no bow and any throw`() {
        val tween = tween<Float>(durationMillis = 200)

        assertNull(bowSpec(tween))
        assertEquals(Float.MAX_VALUE, maxProfileThrow(tween, home, viewer))
    }

    @Test
    fun `its place stays empty until it rests, while a bubble draws again as soon as it is reached`() {
        close(Offset.Zero)
        assertFalse(true in landings, "its place shows it again while it bounces")

        close(Offset.Zero, MediaFlightPlace.Message)
        assertTrue(true in landings)
    }

    @Test
    fun `opened again on its way back it comes back from the bow without a jump`() {
        val key = MediaFlightKey(USER, PHOTO, MediaFlightPlace.ProfileHeader)
        open(key)
        flight.hold = MediaFlightHold(Offset.Zero, 1f, velocity = Offset(SIDEWAYS, 0f))
        run {
            launch { flight.close(specs.at(key.place)) }
            repeat(TURN_AT_FRAME) { yield() }
            launch { flight.open({ home }, { viewer }, specs.at(key.place)) }
        }

        assertEquals(MediaFlightPhase.Open, flight.phase)
        assertEquals(viewer.picture.center.x, frames.last().center.x, 1f)
        val steps = frames.zipWithNext { a, b -> (b.center - a.center).getDistance() }
        assertTrue(steps.max() < LARGEST_STEP, "it jumped: ${steps.max()} px")
    }

    @Test
    fun `opened again on its way back it goes on from where the finger let go, unlike a message's media`() {
        assertTrue(largestStepTurningRound(MediaFlightPlace.ProfileHeader) < LARGEST_STEP, "it jumped: $frames")
        assertEquals(MediaFlightHold.None, flight.hold)
        assertEquals(viewer.picture.center.y, frames.last().center.y, 1f)

        assertTrue(largestStepTurningRound(MediaFlightPlace.Message) > LARGEST_STEP)
    }

    @Test
    fun `a finger that takes hold as the picture turns round keeps its own hold`() {
        val taken = MediaFlightHold(Offset(0f, BOW), 0.9f)
        largestStepTurningRound(MediaFlightPlace.ProfileHeader) { flight.hold = taken }

        assertEquals(taken, flight.hold)
    }

    /** The farthest the picture goes in a frame when it opens again soon after the finger let it go, far down. */
    private fun largestStepTurningRound(
        place: MediaFlightPlace,
        whileOpening: () -> Unit = {},
    ): Float {
        open(MediaFlightKey(USER, PHOTO, place))
        flight.hold = MediaFlightHold(Offset(0f, HELD), 0.7f, scrim = 0.2f, roundness = 0.5f)
        run {
            launch { flight.close(specs.at(place)) }
            repeat(2) { yield() }
            launch { flight.open({ home }, { viewer }, specs.at(place)) }
            repeat(2) { yield() }
            whileOpening()
        }
        return frames.zipWithNext { a, b -> (b.center - a.center).getDistance() }.max()
    }

    @Test
    fun `when nothing can fly any more a new opening starts at home, not where the bow was`() {
        val key = MediaFlightKey(USER, PHOTO, MediaFlightPlace.ProfileHeader)
        var shown = true
        var start = Rect.Zero
        flight.away = key
        run { flight.open({ home.takeIf { shown } }, { viewer }, specs.at(key.place)) }
        flight.hold = MediaFlightHold(Offset.Zero, 1f, velocity = Offset(SIDEWAYS, 0f))
        run {
            launch { flight.close(specs.at(key.place)) }
            repeat(TURN_AT_FRAME) { yield() }
            shown = false
            launch { flight.close(specs.at(key.place)) }
            repeat(FADES_FOR_FRAMES) { yield() }
            shown = true
            assertTrue(flight.frame(into), "the fade has ended already")
            start = into.visible.toRect()
        }

        assertEquals(home.picture.center.x, start.center.x, DELTA)
    }

    @Test
    fun `an open picture whose place has left the screen still follows the finger, unlike a message's media`() {
        assertTrue(heldWithoutItsPlace(MediaFlightPlace.ProfileCarousel))
        assertEquals(
            viewer.picture.center.y + BOW,
            into.visible
                .toRect()
                .center.y,
            DELTA,
        )

        assertFalse(heldWithoutItsPlace(MediaFlightPlace.Message))
    }

    /** Whether the open picture has a frame while the finger holds it and its [place] is gone. */
    private fun heldWithoutItsPlace(place: MediaFlightPlace): Boolean {
        var shown = true
        flight.away = MediaFlightKey(USER, PHOTO, place)
        run { flight.open({ home.takeIf { shown } }, { viewer }, specs.at(place)) }
        flight.hold = MediaFlightHold(Offset(0f, BOW), 1f)
        shown = false
        return flight.frame(into)
    }

    /** Opens the picture at [place] to rest, then closes it with the finger's [velocity]; [frames] are the close's. */
    private fun close(
        velocity: Offset,
        place: MediaFlightPlace = MediaFlightPlace.ProfileHeader,
    ) {
        open(MediaFlightKey(USER, PHOTO, place))
        flight.hold = MediaFlightHold(Offset.Zero, 1f, velocity = velocity)
        run { flight.close(specs.at(place)) }
    }

    private fun open(key: MediaFlightKey) {
        flight.away = key
        run { flight.open({ home }, { viewer }, specs.at(key.place)) }
        frames.clear()
        landings.clear()
    }

    private fun narrowest() = frames.minOf { it.width }

    private fun assertHome() {
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertEquals(home.picture.center.x, frames.last().center.x, 1f)
        assertEquals(home.picture.center.y, frames.last().center.y, 1f)
        assertEquals(home.picture.width, frames.last().width, 1f)
    }

    /** Runs [block] on a 120 Hz display's frames and records where the picture is in each. */
    private fun run(block: suspend CoroutineScope.() -> Unit) =
        runTest {
            val clock = BroadcastFrameClock()
            withContext(clock) {
                val flown = launch { block() }
                var time = 0L
                while (flown.isActive) {
                    yield()
                    time += FRAME_NANOS
                    clock.sendFrame(time)
                    yield()
                    if (flight.frame(into)) frames += into.visible.toRect()
                    landings += flight.landed
                }
            }
        }

    private fun MutableRect.toRect() = Rect(left, top, right, bottom)

    private companion object {
        const val FRAME_NANOS = 1_000_000_000L / 120
        const val DELTA = 0.05f
        const val SIDEWAYS = 1500f
        const val HARD = 20_000f
        const val BOW = 10f
        const val HELD = 250f
        const val LARGEST_STEP = 40f
        const val TURN_AT_FRAME = 12
        const val FADES_FOR_FRAMES = 6
        const val USER = 42L
        const val PHOTO = 7L
        val HEADER = MediaFlightEnd(Rect(145f, 60f, 265f, 180f))
        val PHONE = MediaFlightEnd(Rect(0f, 240f, 410f, 650f))
    }
}
