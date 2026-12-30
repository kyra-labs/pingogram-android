package dev.kyralabs.pingogram.core.datastore

import java.time.Instant

/**
 * What the in-app updater keeps on the device ([DataStoreAppUpdateStore]).
 *
 * @property checksDaily the user's switch, and the only one of these in backups.
 * @property lastCheckedAt when GitHub last answered.
 * @property lastFailedAt when a check last failed, null once one after it succeeded.
 * @property release the newer release that check found, in the form of its `update.json`; null for none.
 * @property hiddenVersionCode the version whose card "Not now" hid, until [hiddenUntil].
 */
data class AppUpdateRecord(
    val checksDaily: Boolean = true,
    val lastCheckedAt: Instant? = null,
    val lastFailedAt: Instant? = null,
    val release: String? = null,
    val hiddenVersionCode: Long? = null,
    val hiddenUntil: Instant? = null,
)
