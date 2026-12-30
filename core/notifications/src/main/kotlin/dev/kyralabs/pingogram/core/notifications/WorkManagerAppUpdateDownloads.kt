package dev.kyralabs.pingogram.core.notifications

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.workDataOf
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownload
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloads
import dev.kyralabs.pingogram.core.domain.repository.NetworkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import dev.kyralabs.pingogram.core.domain.model.NetworkType as DeviceNetworkType

/**
 * [AppUpdateDownloads] on WorkManager: unique work of [AppUpdateWorker] for each version, which waits for a connection
 * and goes on by itself once there is one. What is on the phone is read from [downloader], as WorkManager forgets
 * finished work after a day. Made by hand, not by Hilt, like everything only the updater needs.
 */
class WorkManagerAppUpdateDownloads(
    private val context: Context,
    private val downloader: AppUpdateDownloader,
    private val network: NetworkRepository,
) : AppUpdateDownloads {
    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    override fun download(update: AppUpdate): Flow<AppUpdateDownload> {
        val work = workManager.getWorkInfosForUniqueWorkFlow(workName(update)).map { it.lastOrNull() }
        val isOffline = network.networkStatus.map { it.type == DeviceNetworkType.None }.distinctUntilChanged()
        return combine(work, isOffline) { info, offline -> stateOf(update, info, offline) }.distinctUntilChanged()
    }

    private suspend fun stateOf(
        update: AppUpdate,
        info: WorkInfo?,
        isOffline: Boolean,
    ): AppUpdateDownload {
        val stored = downloader.stored(update)
        if (stored.isReady) return AppUpdateDownload.Ready(stored.bytes)
        return when (info?.state) {
            WorkInfo.State.RUNNING -> {
                AppUpdateDownload.Running(maxOf(stored.bytes, info.progress.getLong(AppUpdateWorker.BYTES, 0)))
            }

            // Online it is about to run: just started, or between two tries.
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                if (isOffline) AppUpdateDownload.Waiting(stored.bytes) else AppUpdateDownload.Running(stored.bytes)
            }

            WorkInfo.State.FAILED -> {
                info.reason()?.let { AppUpdateDownload.Failed(it, stored.bytes) }
                    ?: AppUpdateDownload.NotStarted(stored.bytes)
            }

            WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED, null -> {
                AppUpdateDownload.NotStarted(stored.bytes)
            }
        }
    }

    override fun start(update: AppUpdate) {
        val request =
            OneTimeWorkRequestBuilder<AppUpdateWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                // The user waits for it, so it goes on soon after a break.
                .setBackoffCriteria(BackoffPolicy.LINEAR, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .setInputData(
                    workDataOf(
                        AppUpdateWorker.VERSION_CODE to update.versionCode,
                        AppUpdateWorker.VERSION_NAME to update.versionName,
                        AppUpdateWorker.SIZE to update.file.size,
                    ),
                ).addTag(TAG)
                .addTag(workName(update))
                .build()
        workManager.enqueueUniqueWork(workName(update), ExistingWorkPolicy.KEEP, request)
    }

    override fun cancel(update: AppUpdate) {
        workManager.cancelUniqueWork(workName(update))
    }

    override suspend fun keepOnly(update: AppUpdate?) {
        val kept = update?.let(::workName)
        workManager
            .getWorkInfosByTagFlow(TAG)
            .first()
            .filter { kept !in it.tags && !it.state.isFinished }
            .forEach { workManager.cancelWorkById(it.id) }
        downloader.keepOnly(update)
    }

    private fun WorkInfo.reason(): AppUpdateDownloadResult? {
        val name = outputData.getString(AppUpdateWorker.REASON)
        return AppUpdateDownloadResult.entries.firstOrNull { it.name == name }
    }

    internal companion object {
        /** Every update's download. */
        const val TAG = "app_update"

        fun workName(update: AppUpdate) = "app_update_${update.versionCode}"
    }
}
