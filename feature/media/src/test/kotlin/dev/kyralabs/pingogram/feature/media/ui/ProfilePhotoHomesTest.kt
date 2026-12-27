package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace.ProfileCarousel
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace.ProfileHeader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Which place a user's profile photo goes home to ([ProfilePhotoHomes]). */
class ProfilePhotoHomesTest {
    private val homes = ProfilePhotoHomes(headerPhotoId = SHOWN)

    @Test
    fun `the header takes back its photo if it was tapped there, else the carousel does`() {
        assertEquals(ProfileHeader, homes.homeOf(SHOWN, openedFrom = ProfileHeader))
        assertEquals(ProfileCarousel, homes.homeOf(SHOWN, openedFrom = ProfileCarousel))
        assertEquals(ProfileCarousel, homes.homeOf(SHOWN, openedFrom = null))
    }

    @Test
    fun `every other photo goes to the carousel, wherever the viewer was opened from`() {
        listOf(ProfileHeader, ProfileCarousel).forEach {
            assertEquals(ProfileCarousel, homes.homeOf(OTHER, openedFrom = it))
        }
    }

    @Test
    fun `a photo that only the header has goes there, also from a viewer opened in the carousel`() {
        val onlyThere = homes.copy(onlyInHeader = true)

        assertEquals(ProfileHeader, onlyThere.homeOf(SHOWN, openedFrom = ProfileCarousel))
        assertEquals(ProfileCarousel, onlyThere.homeOf(OTHER, openedFrom = ProfileHeader))
    }

    private companion object {
        const val SHOWN = 9L
        const val OTHER = 8L
    }
}
