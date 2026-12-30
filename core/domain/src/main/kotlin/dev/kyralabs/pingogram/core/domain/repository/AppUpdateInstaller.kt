package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateInstall
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Installs a downloaded update over the running app (`docs/adr/0056-in-app-updater.md`). */
interface AppUpdateInstaller {
    val state: StateFlow<AppUpdateInstall>

    /** The user is in one of Pingogram's calls, which an update would end. */
    val isInCall: Flow<Boolean>

    /** Whether the user lets Pingogram install apps; it changes in Android's settings, so ask again on return. */
    fun isAllowed(): Boolean

    /** Hands the checked file of [update] to Android, which may ask the user. */
    fun install(update: AppUpdate)

    /**
     * Opens the file of [update] in Android's own installer, for phones that refuse [install]; false when it cannot be
     * opened.
     */
    fun openInstaller(update: AppUpdate): Boolean
}
