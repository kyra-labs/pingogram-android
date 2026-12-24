package dev.kyralabs.pingogram.core.domain.repository

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * The last day the holidays' snow fell in the Chats header (`REQUIREMENTS.md` FR-X31), which it does once a day. Kept
 * on this device, across logouts and for all its accounts, and left out of backups.
 */
interface HolidaySnowRepository {
    /** The last day it fell, then every change; null if it never did or that cannot be read. */
    val lastFell: Flow<LocalDate?>

    /** Saves that it fell on [day], the date where the user is. If that cannot be written, it may fall once more. */
    suspend fun setLastFell(day: LocalDate)
}
