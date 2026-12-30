package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.StoredAppUpdate

/** Brings an update's file to the phone and checks it (`docs/adr/0056-in-app-updater.md`); the worker calls it. */
interface AppUpdateDownloader {
    /** What is on the phone of [update]'s file. */
    suspend fun stored(update: AppUpdate): StoredAppUpdate

    /**
     * Downloads the file of [update], going on where an earlier try stopped, and checks it. [onProgress] hears how many
     * bytes are there after every part read, far more often than anything has to show it. Cancelled, it keeps what is
     * there.
     */
    suspend fun download(
        update: AppUpdate,
        onProgress: suspend (bytes: Long) -> Unit,
    ): AppUpdateDownloadResult

    /** Deletes what is there of every other version, or of all of them. */
    suspend fun keepOnly(update: AppUpdate?)
}
