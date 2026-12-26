package dev.kyralabs.pingogram.core.ui.transition

/**
 * Which picture on the screen a [MediaFlight] leaves from and lands on: a profile's header and its carousel can show
 * the same photo at once, and only the one that was tapped flies.
 */
enum class MediaFlightPlace {
    /** A message's media, in its bubble. */
    Message,

    /** The picture in the header of a profile, or of a group's or channel's page. */
    ProfileHeader,

    /** A photo in a profile's carousel. */
    ProfileCarousel,
    ;

    /** Whether a profile picture is here, which flies on a spring of its own ([profilePictureSpec]). */
    val isProfile: Boolean get() = this != Message
}
