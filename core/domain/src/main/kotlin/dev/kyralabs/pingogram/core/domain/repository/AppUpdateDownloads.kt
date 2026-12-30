package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownload
import kotlinx.coroutines.flow.Flow

/** The download of an update in the background, which the user starts and stops (`docs/adr/0056-in-app-updater.md`). */
interface AppUpdateDownloads {
    /** How far the download of [update] is, then every change, about once a second while it runs. */
    fun download(update: AppUpdate): Flow<AppUpdateDownload>

    /** Downloads [update], or goes on with it; nothing if that is running already. */
    fun start(update: AppUpdate)

    /** Stops the download; what is there stays for the next [start]. */
    fun cancel(update: AppUpdate)

    /** Stops the downloads of every other version, or of all of them, and deletes their files. */
    suspend fun keepOnly(update: AppUpdate?)
}
