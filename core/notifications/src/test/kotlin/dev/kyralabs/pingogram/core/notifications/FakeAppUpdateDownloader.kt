package dev.kyralabs.pingogram.core.notifications

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.StoredAppUpdate
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import kotlin.time.TimeSource

/** Downloads as [onDownload] says; also makes the [AppUpdateWorker] that uses it, with [updates]. */
internal class FakeAppUpdateDownloader(
    private val updates: AppUpdateRepository,
    private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : WorkerFactory(),
    AppUpdateDownloader {
    var stored = StoredAppUpdate(bytes = 0, isReady = false)
    var onDownload: suspend (onProgress: suspend (Long) -> Unit) -> AppUpdateDownloadResult = {
        AppUpdateDownloadResult.Ready
    }
    val downloaded = mutableListOf<AppUpdate>()
    val kept = mutableListOf<AppUpdate?>()

    override suspend fun stored(update: AppUpdate): StoredAppUpdate = stored

    override suspend fun download(
        update: AppUpdate,
        onProgress: suspend (bytes: Long) -> Unit,
    ): AppUpdateDownloadResult {
        downloaded += update
        return onDownload(onProgress)
    }

    override suspend fun keepOnly(update: AppUpdate?) {
        kept += update
    }

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker =
        AppUpdateWorker(
            appContext,
            workerParameters,
            object : AppUpdateWorker.Dependencies {
                override fun appUpdateRepository() = updates

                override fun appUpdateDownloader() = this@FakeAppUpdateDownloader
            },
            time,
        )
}
