package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.NetworkType
import dev.kyralabs.pingogram.core.domain.model.StoredAppUpdate
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.NetworkRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

/**
 * [AppUpdateDownloader] from the release on GitHub into [files] ([UpdateTransfer]), checked by [isGenuine] before the
 * file gets the name that may be installed. A lost connection is tried again a few times; every byte that arrives
 * starts the count anew.
 */
internal class HttpUpdateDownloader(
    private val transfer: UpdateTransfer,
    private val files: UpdateFiles,
    private val isGenuine: (file: File, update: AppUpdate) -> Boolean,
    private val network: NetworkRepository,
    private val io: CoroutineDispatcher,
    private val freeSpace: (File) -> Long = File::getUsableSpace,
) : AppUpdateDownloader {
    /** One at a time: a cancelled download may still wait for the network while the next one starts. */
    private val downloading = Mutex()

    override suspend fun stored(update: AppUpdate): StoredAppUpdate =
        withContext(io) { StoredAppUpdate(files.bytes(update), files.checked(update).exists()) }

    override suspend fun keepOnly(update: AppUpdate?) = withContext(io) { files.keepOnly(update) }

    override suspend fun download(
        update: AppUpdate,
        onProgress: suspend (bytes: Long) -> Unit,
    ): AppUpdateDownloadResult =
        downloading.withLock {
            withContext(io) {
                files.folder.mkdirs()
                files.keepOnly(update)
                when {
                    files.checked(update).exists() -> AppUpdateDownloadResult.Ready
                    !hasRoomFor(update) -> AppUpdateDownloadResult.NoRoom
                    else -> transferAll(update, onProgress) ?: check(update)
                }
            }
        }

    /** The rest of the file and, for Android's installer, its size once more. */
    private fun hasRoomFor(update: AppUpdate): Boolean =
        freeSpace(files.folder) >= update.file.size * 2 - files.part(update).length()

    /** Null once the part is whole. */
    private suspend fun transferAll(
        update: AppUpdate,
        onProgress: suspend (bytes: Long) -> Unit,
    ): AppUpdateDownloadResult? {
        var failures = 0
        var end: AppUpdateDownloadResult? = null
        while (end == null && files.part(update).length() < update.file.size) {
            val before = files.part(update).length()
            try {
                transfer.resume(update, onProgress)
            } catch (_: IOException) {
                failures = if (files.part(update).length() > before) 1 else failures + 1
                end = reasonToStop(update, failures)
                if (end == null) delay(PAUSES[failures - 1])
            }
        }
        return end
    }

    /** Why another try makes no sense after this many [failures] in a row, or null when it does. */
    private fun reasonToStop(
        update: AppUpdate,
        failures: Int,
    ): AppUpdateDownloadResult? =
        when {
            network.networkStatus.value.type == NetworkType.None -> AppUpdateDownloadResult.Offline

            // A full phone fails like a lost connection, in the middle of a file.
            !hasRoomFor(update) -> AppUpdateDownloadResult.NoRoom

            failures > PAUSES.size -> AppUpdateDownloadResult.NoConnection

            else -> null
        }

    private fun check(update: AppUpdate): AppUpdateDownloadResult {
        val part = files.part(update)
        val isReady = isGenuine(part, update) && part.renameTo(files.checked(update))
        if (!isReady) part.delete()
        files.tag(update).delete()
        return if (isReady) AppUpdateDownloadResult.Ready else AppUpdateDownloadResult.NotGenuine
    }

    private companion object {
        /** Before each new try. */
        val PAUSES = listOf(2.seconds, 5.seconds, 10.seconds)
    }
}
