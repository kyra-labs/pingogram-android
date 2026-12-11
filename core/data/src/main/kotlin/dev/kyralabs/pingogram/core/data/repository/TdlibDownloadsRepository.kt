package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.tdlibPriority
import dev.kyralabs.pingogram.core.data.mapper.toDownloadCounts
import dev.kyralabs.pingogram.core.data.mapper.toDownloadEntry
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.DownloadsPage
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [DownloadsRepository] on TDLib's downloads list: `searchFileDownloads` (newest first, paged by TDLib's offset, with
 * an empty query), `addFileToDownloads`, `toggleDownloadIsPaused`, `toggleAllDownloadsArePaused`,
 * `removeFileFromDownloads`, `removeAllFilesFromDownloads`, and the updates that change it:
 * `updateFileAddedToDownloads`, `updateFileDownload` and `updateFileRemovedFromDownloads`. Nothing is cached, so it
 * is no `TdlibUpdateCache`. Nothing about a file or its message is logged.
 */
@AccountScoped
class TdlibDownloadsRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        @ApplicationScope private val scope: CoroutineScope,
    ) : DownloadsRepository {
        override suspend fun page(
            filter: DownloadsFilter,
            offset: String,
            limit: Int,
        ): Outcome<DownloadsPage> {
            val downloading = filter == DownloadsFilter.Downloading
            val search = TdApi.SearchFileDownloads("", downloading, !downloading, offset, limit)
            return client.request(search).map { found ->
                DownloadsPage(
                    entries = found.files.mapNotNull { it?.toDownloadEntry() }.toImmutableList(),
                    counts = found.totalCounts.toDownloadCounts(),
                    nextOffset = found.nextOffset.orEmpty(),
                )
            }
        }

        override val changes: Flow<DownloadsChange> =
            client.updateRouter(scope).updates(DOWNLOADS_UPDATES).mapNotNull { update ->
                when (update) {
                    is TdApi.UpdateFileAddedToDownloads -> {
                        update.fileDownload?.toDownloadEntry()?.let {
                            DownloadsChange.Added(it, update.counts.toDownloadCounts())
                        }
                    }

                    is TdApi.UpdateFileDownload -> {
                        DownloadsChange.Changed(
                            update.fileId,
                            update.completeDate.toLong(),
                            update.isPaused,
                            update.counts.toDownloadCounts(),
                        )
                    }

                    is TdApi.UpdateFileRemovedFromDownloads -> {
                        DownloadsChange.Removed(update.fileId, update.counts.toDownloadCounts())
                    }

                    else -> {
                        null
                    }
                }
            }

        override suspend fun add(
            fileId: Int,
            chatId: Long,
            messageId: Long,
        ): Outcome<Unit> =
            client
                .request(TdApi.AddFileToDownloads(fileId, chatId, messageId, DownloadPriority.Requested.tdlibPriority))
                .map { }

        override suspend fun setPaused(
            fileIds: Collection<Int>,
            paused: Boolean,
        ): Outcome<Unit> = all(fileIds.map { TdApi.ToggleDownloadIsPaused(it, paused) })

        override suspend fun setAllPaused(paused: Boolean): Outcome<Unit> =
            client.request(TdApi.ToggleAllDownloadsArePaused(paused)).map { }

        override suspend fun remove(
            fileIds: Collection<Int>,
            deleteFromPhone: Boolean,
        ): Outcome<Unit> = all(fileIds.map { TdApi.RemoveFileFromDownloads(it, deleteFromPhone) })

        override suspend fun clearDownloaded(deleteFromPhone: Boolean): Outcome<Unit> =
            client.request(TdApi.RemoveAllFilesFromDownloads(false, true, deleteFromPhone)).map { }

        /** Sends every one of [requests] at once, so one refused leaves none untried; the first refusal, if any. */
        private suspend fun all(requests: List<TdApi.Function<TdApi.Ok>>): Outcome<Unit> {
            val results = coroutineScope { requests.map { async { client.request(it) } }.awaitAll() }
            return results.firstOrNull { it is Outcome.Failure }?.map { } ?: Outcome.Success(Unit)
        }
    }

/** The updates [TdlibDownloadsRepository.changes] reads. */
private val DOWNLOADS_UPDATES =
    setOf(
        TdApi.UpdateFileAddedToDownloads::class,
        TdApi.UpdateFileDownload::class,
        TdApi.UpdateFileRemovedFromDownloads::class,
    )
