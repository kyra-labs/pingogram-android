package dev.kyralabs.pingogram.core.domain.model

import java.time.Instant

/**
 * What the in-app updater knows and may do.
 *
 * @property checksDaily it asks GitHub by itself once a day (the "Check for updates" switch).
 * @property lastCheckedAt when GitHub last answered, or null when it never did.
 * @property update the newest version, while it is newer than the installed one.
 * @property showsCard the chat list tells of [update]: the switch is on and "Not now" was not tapped in the last days.
 */
data class AppUpdateStatus(
    val checksDaily: Boolean = true,
    val lastCheckedAt: Instant? = null,
    val update: AppUpdate? = null,
    val showsCard: Boolean = false,
)

/** What a check for an update came to; what it found is in [AppUpdateStatus]. */
enum class AppUpdateCheck {
    /** GitHub answered. */
    Done,

    /** GitHub could not be reached. */
    NoConnection,

    /** GitHub answered, but not with a release the app can read. */
    Failed,
}
