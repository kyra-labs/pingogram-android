package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.datastore.AppUpdateRecord
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** The 24 hours, the hour after a failure and the seven days, to the second. */
class UpdateScheduleTest {
    private val now = Instant.parse("2027-01-05T09:41:00Z")
    private val second = Duration.ofSeconds(1)

    private fun isDue(
        checked: Duration? = null,
        failed: Duration? = null,
        checksDaily: Boolean = true,
    ) = UpdateSchedule.isCheckDue(
        AppUpdateRecord(checksDaily, lastCheckedAt = checked?.let(now::minus), lastFailedAt = failed?.let(now::minus)),
        now,
    )

    @Test
    fun `a check is due at first, and 24 hours after the last answer`() {
        assertTrue(isDue())
        assertFalse(isDue(checked = Duration.ZERO))
        assertFalse(isDue(checked = Duration.ofHours(24) - second))
        assertTrue(isDue(checked = Duration.ofHours(24)))
    }

    @Test
    fun `after a failure it is due an hour later, but never within a day of an answer`() {
        assertFalse(isDue(failed = Duration.ofHours(1) - second))
        assertTrue(isDue(failed = Duration.ofHours(1)))
        assertFalse(isDue(checked = Duration.ofHours(30), failed = Duration.ofMinutes(5)))
        assertTrue(isDue(checked = Duration.ofHours(30), failed = Duration.ofHours(2)))
        assertFalse(isDue(checked = Duration.ofHours(5), failed = Duration.ofHours(2)))
    }

    @Test
    fun `it is never due with the switch off`() {
        assertFalse(isDue(checksDaily = false))
        assertFalse(isDue(checked = Duration.ofDays(90), checksDaily = false))
    }

    @Test
    fun `a clock that was set back stops nothing`() {
        assertTrue(isDue(checked = Duration.ofDays(-300)))
        assertTrue(isDue(failed = Duration.ofDays(-300)))
    }

    @Test
    fun `'Not now' hides one version for seven days`() {
        val record = AppUpdateRecord(hiddenVersionCode = 2_100_000, hiddenUntil = UpdateSchedule.hiddenUntil(now))

        fun isHidden(
            after: Duration,
            versionCode: Long = 2_100_000,
        ) = UpdateSchedule.isCardHidden(record, versionCode, now + after)

        assertTrue(isHidden(Duration.ZERO))
        assertTrue(isHidden(Duration.ofDays(7) - second))
        assertFalse(isHidden(Duration.ofDays(7)))
        assertFalse(isHidden(Duration.ZERO, versionCode = 2_100_100))
        assertFalse(isHidden(Duration.ofDays(-300)))
        assertFalse(UpdateSchedule.isCardHidden(AppUpdateRecord(), 2_100_000, now))
    }
}
