package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.DownloadsPage
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * [DownloadsRepository] in memory: the list is [files], newest first by [DownloadEntry.addedAt], paged by index;
 * every write changes it and emits its [changes] as TDLib would. Reads fail with [pageFailure], writes with [failure],
 * while set. [added] records [add]'s files (chat, message and file ids), which go on no list by themselves.
 */
class FakeDownloadsRepository : DownloadsRepository {
    var files: List<DownloadEntry> = emptyList()
    var pageFailure: DomainError? = null
    var failure: DomainError? = null
    val added = mutableListOf<Triple<Long, Long, Int>>()

    /** The files [remove] deleted from the phone too, in order. */
    val deleted = mutableListOf<Int>()

    private val emitted = MutableSharedFlow<DownloadsChange>(extraBufferCapacity = BUFFER)

    override val changes: Flow<DownloadsChange> = emitted

    val counts: DownloadCounts
        get() =
            DownloadCounts(
                active = files.count { !it.isCompleted && !it.isPaused },
                paused = files.count { !it.isCompleted && it.isPaused },
                completed = files.count { it.isCompleted },
            )

    /** Emits [change] as TDLib's update would, without changing [files]. */
    fun emit(change: DownloadsChange) {
        emitted.tryEmit(change)
    }

    override suspend fun page(
        filter: DownloadsFilter,
        offset: String,
        limit: Int,
    ): Outcome<DownloadsPage> {
        pageFailure?.let { return Outcome.Failure(it) }
        val matching =
            files
                .filter { it.isCompleted == (filter == DownloadsFilter.Downloaded) }
                .sortedByDescending { it.addedAt }
        val start = offset.toIntOrNull() ?: 0
        val end = (start + limit).coerceAtMost(matching.size)
        val next = if (end < matching.size) end.toString() else ""
        return Outcome.Success(DownloadsPage(matching.subList(start, end).toImmutableList(), counts, next))
    }

    override suspend fun add(
        fileId: Int,
        chatId: Long,
        messageId: Long,
    ): Outcome<Unit> = write { added += Triple(chatId, messageId, fileId) }

    override suspend fun setPaused(
        fileIds: Collection<Int>,
        paused: Boolean,
    ): Outcome<Unit> =
        write {
            files = files.map { if (it.fileId in fileIds && !it.isCompleted) it.copy(isPaused = paused) else it }
            files
                .filter { it.fileId in fileIds && !it.isCompleted }
                .forEach { emit(DownloadsChange.Changed(it.fileId, it.completedAt, paused, counts)) }
        }

    override suspend fun setAllPaused(paused: Boolean): Outcome<Unit> =
        setPaused(files.filterNot { it.isCompleted }.map { it.fileId }, paused)

    override suspend fun remove(
        fileIds: Collection<Int>,
        deleteFromPhone: Boolean,
    ): Outcome<Unit> =
        write {
            val gone = files.filter { it.fileId in fileIds }
            files = files - gone.toSet()
            gone.forEach { emit(DownloadsChange.Removed(it.fileId, counts)) }
            if (deleteFromPhone) deleted += gone.map { it.fileId }
        }

    override suspend fun clearDownloaded(deleteFromPhone: Boolean): Outcome<Unit> =
        remove(files.filter { it.isCompleted }.map { it.fileId }, deleteFromPhone)

    private inline fun write(block: () -> Unit): Outcome<Unit> {
        failure?.let { return Outcome.Failure(it) }
        block()
        return Outcome.Success(Unit)
    }

    private companion object {
        const val BUFFER = 64
    }
}
