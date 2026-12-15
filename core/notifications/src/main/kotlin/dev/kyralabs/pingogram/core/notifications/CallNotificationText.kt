package dev.kyralabs.pingogram.core.notifications

/** The incoming call notification subtitle for voice or video calls, ringing or silenced by Focus. */
internal fun incomingCallText(
    rings: Boolean,
    isVideo: Boolean,
): Int =
    when {
        rings && isVideo -> R.string.call_notification_incoming_video
        rings -> R.string.call_notification_incoming
        isVideo -> R.string.call_notification_incoming_video_focus
        else -> R.string.call_notification_incoming_focus
    }
