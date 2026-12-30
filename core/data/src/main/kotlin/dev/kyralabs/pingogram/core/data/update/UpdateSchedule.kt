package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.datastore.AppUpdateRecord
import java.time.Duration
import java.time.Instant

/** The times of the daily check and of "Not now" (`docs/adr/0056-in-app-updater.md`). */
internal object UpdateSchedule {
    private val AFTER_CHECK: Duration = Duration.ofHours(24)
    private val AFTER_FAILURE: Duration = Duration.ofHours(1)
    private val HIDDEN: Duration = Duration.ofDays(7)

    /** A day after the last answer and an hour after the last failure. */
    fun isCheckDue(
        record: AppUpdateRecord,
        now: Instant,
    ): Boolean =
        record.checksDaily &&
            !now.isWithin(AFTER_CHECK, record.lastCheckedAt) &&
            !now.isWithin(AFTER_FAILURE, record.lastFailedAt)

    /** "Not now" was tapped for this version in the last seven days. */
    fun isCardHidden(
        record: AppUpdateRecord,
        versionCode: Long,
        now: Instant,
    ): Boolean = record.hiddenVersionCode == versionCode && now.isWithin(HIDDEN, record.hiddenUntil?.minus(HIDDEN))

    fun hiddenUntil(now: Instant): Instant = now.plus(HIDDEN)

    /**
     * Less than [duration] has passed since [start]. A start in the future is a clock that was set back, which must not
     * stop the checks for as long as it was wrong.
     */
    private fun Instant.isWithin(
        duration: Duration,
        start: Instant?,
    ): Boolean = start != null && this >= start && this < start.plus(duration)
}
