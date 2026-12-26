package dev.kyralabs.pingogram.core.domain.model

/**
 * A user's or chat's photo: [small] (160 × 160 px) for avatars, [big] (640 × 640 px) for profiles, and a
 * [minithumbnail] to show blurred while [small] downloads. TDLib can download the files only until the photo changes.
 * [id] is the photo's among a user's profile photos (`UserProfilePhoto.id`); 0 for a group's or channel's, which TDLib
 * names no id for.
 */
data class ProfilePhoto(
    val small: FileRef,
    val big: FileRef,
    val minithumbnail: Minithumbnail?,
    val id: Long = 0,
)
