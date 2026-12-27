package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.kyralabs.pingogram.core.ui.theme.ExpressiveMotionScheme
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.min

/**
 * What a profile picture's flight has of its own: corners that are a share of the size it shows at, so a circle stays
 * one as it grows, the picture's spring, and a place of its own on the screen.
 */
class ProfilePictureFlightTest {
    private val frame = MediaFlightFrame()

    @Test
    fun `a circle is one at its place, square at the viewer, and half round halfway`() {
        assertEquals(CIRCLE.width / 2f, radiusAt(0f), DELTA)
        assertEquals(HALF * frameSideAt(HALF) / 2f, radiusAt(HALF), DELTA)
        assertEquals(0f, radiusAt(1f), DELTA)
    }

    @Test
    fun `past both ends the picture is never rounder than a circle nor less than square`() {
        assertEquals(frameSideAt(-OVERSHOOT) / 2f, radiusAt(-OVERSHOOT), DELTA)
        assertEquals(0f, radiusAt(1f + OVERSHOOT), DELTA)
    }

    @Test
    fun `corners short of a circle bounce with the picture`() {
        val carousel = HEADER.copy(corners = MediaFlightCorners(HALF, HALF, HALF, HALF))

        assertTrue(roundnessAt(-OVERSHOOT, carousel) > HALF)
        assertEquals(HALF, roundnessAt(0f, carousel), DELTA)
    }

    @Test
    fun `each corner has its own roundness, so a wide header is square at the top`() {
        val wide = HEADER.copy(visible = VIEWER.picture, corners = MediaFlightCorners(0f, 0f, HALF, HALF))

        frame.set(wide, VIEWER, 0f)

        val radius = HALF * VIEWER.picture.width / 2f
        assertArrayEquals(floatArrayOf(0f, 0f, radius, radius), frame.corners, DELTA)
    }

    @Test
    fun `the finger rounds the viewer's photo, and a photo let go there gets rounder on its way to the circle`() {
        val held = VIEWER.held(MediaFlightHold(Offset(0f, 90f), scale = 0.8f, roundness = HALF))

        fun roundness(progress: Float): Float {
            frame.set(HEADER, held, progress)
            return frame.corners[TOP_LEFT] / (min(frame.visible.width, frame.visible.height) / 2f)
        }

        assertEquals(HALF, roundness(1f), DELTA)
        assertEquals((1f + HALF) / 2f, roundness(0.5f), DELTA)
        assertEquals(1f, roundness(0f), DELTA)
    }

    @Test
    fun `a picture turned inside out has no corners`() {
        frame.set(HEADER, VIEWER, -2f)

        assertArrayEquals(FloatArray(MEDIA_FLIGHT_CORNERS), frame.corners, 0f)
    }

    @Test
    fun `the picture's spring is as stiff as the scheme's default and bounces more`() {
        val scheme = ExpressiveMotionScheme.defaultSpatialSpec<Float>() as SpringSpec<Float>
        val picture = ExpressiveMotionScheme.profilePictureSpec<Float>() as SpringSpec<Float>

        assertEquals(scheme.stiffness, picture.stiffness)
        assertEquals(0.7f, picture.dampingRatio)
        assertTrue(picture.dampingRatio < scheme.dampingRatio)
    }

    @Test
    fun `only a profile picture flies on the picture's spring`() {
        val specs =
            MediaFlightSpecs(
                spatial = ExpressiveMotionScheme.defaultSpatialSpec(),
                scrimIn = ExpressiveMotionScheme.defaultEffectsSpec(),
                scrimOut = ExpressiveMotionScheme.fastEffectsSpec(),
                profile = ExpressiveMotionScheme.profilePictureSpec(),
            )

        assertSame(specs, specs.at(MediaFlightPlace.Message))
        listOf(MediaFlightPlace.ProfileHeader, MediaFlightPlace.ProfileCarousel).forEach { place ->
            assertEquals(specs.copy(spatial = specs.profile), specs.at(place))
        }
    }

    @Test
    fun `a photo is the same media in the header and in the carousel, which are two places`() {
        val header = MediaFlightKey(USER, PHOTO, MediaFlightPlace.ProfileHeader)
        val carousel = header.copy(place = MediaFlightPlace.ProfileCarousel)

        assertFalse(header == carousel)
        assertTrue(header.isSameMedia(carousel))
        assertFalse(header.isSameMedia(header.copy(mediaId = PHOTO + 1)))
        assertFalse(header.isSameMedia(header.copy(chatId = USER + 1)))
    }

    private fun radiusAt(progress: Float): Float {
        frame.set(HEADER, VIEWER, progress)
        assertTrue(frame.corners.all { it == frame.corners[TOP_LEFT] })
        return frame.corners[TOP_LEFT]
    }

    private fun roundnessAt(
        progress: Float,
        end: MediaFlightEnd,
    ): Float {
        frame.set(end, VIEWER, progress)
        return frame.corners[TOP_LEFT] / (frame.visible.width / 2f)
    }

    private fun frameSideAt(progress: Float) = CIRCLE.width + (VIEWER.picture.width - CIRCLE.width) * progress

    private companion object {
        const val DELTA = 0.01f
        const val HALF = 0.5f
        const val OVERSHOOT = 0.05f
        const val USER = 42L
        const val PHOTO = 7L
        val CIRCLE = Rect(145f, 60f, 265f, 180f)
        val HEADER =
            MediaFlightEnd(CIRCLE, corners = MediaFlightCorners(1f, 1f, 1f, 1f), relativeCorners = true)
        val VIEWER = MediaFlightEnd(Rect(0f, 240f, 410f, 650f))
    }
}
