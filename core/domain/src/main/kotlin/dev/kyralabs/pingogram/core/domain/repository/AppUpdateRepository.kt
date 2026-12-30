package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AppUpdateCheck
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import kotlinx.coroutines.flow.Flow

/**
 * Whether there is a newer Pingogram on GitHub, for installs that nothing else updates
 * (`docs/adr/0056-in-app-updater.md`).
 */
interface AppUpdateRepository {
    /**
     * Whether Pingogram updates itself here: not in the Play build, not where another app looks after its updates, and
     * not in the demo. While it doesn't, "Check for updates" opens GitHub and nothing else here does anything.
     */
    val isActive: Flow<Boolean>

    /** What is known, read when collected and again after every change. */
    val status: Flow<AppUpdateStatus>

    suspend fun setChecksDaily(enabled: Boolean): Outcome<Unit>

    /** Asks GitHub now, because the user wants to know. */
    suspend fun check(): AppUpdateCheck

    /** Asks GitHub if the daily check is due and allowed now; the chat list calls it when it shows. */
    suspend fun checkIfDue()

    /** "Not now": the chat list says nothing of this version for a week. */
    suspend fun hideCard()
}
