package dev.kyralabs.pingogram.feature.media.navigation

import androidx.navigation.NavGraphBuilder
import dev.kyralabs.pingogram.core.navigation.ProfilePhotoViewerRoute
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoViewer

/**
 * Adds the viewer of a user's profile photos, [ProfilePhotoViewerRoute], to the graph: an overlay destination above
 * their profile, which stays composed below it, as [mediaViewerScreen] is above a conversation. [onBack] leaves it; it
 * handles system back itself, following the predictive back gesture.
 */
fun NavGraphBuilder.profilePhotoViewerScreen(onBack: () -> Unit) {
    overlay<ProfilePhotoViewerRoute> {
        ProvideNavAnimatedVisibilityScope(this) { ProfilePhotoViewer(onBack) }
    }
}
