package dev.kyralabs.pingogram.feature.media.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.navigation.ProfilePhotoViewerRoute
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoViewer

/**
 * Adds the viewer of a user's profile photos, [ProfilePhotoViewerRoute], to the graph: an overlay destination above
 * their profile, which stays composed below it, as [mediaViewerScreen] is above a conversation. The photo flies out of
 * the profile and back (`docs/adr/0053-media-viewer-flight.md`, decision 12). [onBack] leaves it; it handles system
 * back itself, following the predictive back gesture.
 */
fun NavGraphBuilder.profilePhotoViewerScreen(onBack: () -> Unit) {
    overlay<ProfilePhotoViewerRoute>(
        media = { entry -> entry.toRoute<ProfilePhotoViewerRoute>().flightKey },
    ) { entry ->
        // The viewer shows one user's photos: its pages are the ends of that user's flights.
        val userId = remember(entry) { entry.toRoute<ProfilePhotoViewerRoute>().userId }
        CompositionLocalProvider(LocalMediaFlightChat provides userId) {
            ProvideNavAnimatedVisibilityScope(this) { ProfilePhotoViewer(onBack) }
        }
    }
}

/** Opens user [userId]'s profile photo [photoId] in full screen from [place]; once, however often it is tapped. */
fun NavController.navigateToProfilePhoto(
    userId: Long,
    photoId: Long,
    place: MediaFlightPlace,
) {
    val route = ProfilePhotoViewerRoute(userId, photoId, fromHeader = place == MediaFlightPlace.ProfileHeader)
    navigate(route) { launchSingleTop = true }
}

private val ProfilePhotoViewerRoute.flightKey: MediaFlightKey
    get() =
        MediaFlightKey(
            userId,
            photoId,
            if (fromHeader) MediaFlightPlace.ProfileHeader else MediaFlightPlace.ProfileCarousel,
        )
