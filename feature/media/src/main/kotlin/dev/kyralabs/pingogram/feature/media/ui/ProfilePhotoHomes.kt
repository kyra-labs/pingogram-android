package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace

/**
 * Where a user's profile photos go home to as the viewer closes. The profile's header shows the photo [headerPhotoId];
 * [onlyInHeader] says that the carousel does not have it, as one the user set for a contact, or a public one.
 */
@Immutable
data class ProfilePhotoHomes(
    val headerPhotoId: Long?,
    val onlyInHeader: Boolean = false,
) {
    /**
     * The place that photo [photoId] goes home to in a viewer opened from [openedFrom]. The header takes back the photo
     * it shows, where that was tapped or has no other place; every other photo has its place in the carousel.
     */
    fun homeOf(
        photoId: Long,
        openedFrom: MediaFlightPlace?,
    ): MediaFlightPlace =
        if (photoId == headerPhotoId && (onlyInHeader || openedFrom == MediaFlightPlace.ProfileHeader)) {
            MediaFlightPlace.ProfileHeader
        } else {
            MediaFlightPlace.ProfileCarousel
        }
}
