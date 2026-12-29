package dev.kyralabs.pingogram.core.domain.model

/** What installing an update is at. There is no "done": Android ends the app to replace it. */
enum class AppUpdateInstall {
    /** Nothing going on, also while Android asks the user, and after they declined. */
    Idle,

    /** The file is handed to Android. */
    Installing,

    /** Android refused it, for another reason than the user's. */
    Failed,
}
