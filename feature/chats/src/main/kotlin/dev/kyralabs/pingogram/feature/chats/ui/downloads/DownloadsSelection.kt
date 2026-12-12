package dev.kyralabs.pingogram.feature.chats.ui.downloads

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Selection mode on the Downloads page (`docs/DESIGN_SYSTEM.md` §6 "Downloads", Selection), for `DownloadsViewModel`,
 * in [scope]: the selected files of the part shown, by id, with their entries as last seen ([selected], null outside
 * selection mode).
 *
 * - A long press starts it and a tap adds or takes a file ([toggle]); taking the last one ends it, as in chats.
 * - "Select all" takes every file of the part, loaded or not, reading TDLib's list page by page ([selectAll]).
 * - The list's changes keep it current ([start]): a file removed or finished leaves it, one paused or resumed changes.
 *
 * A refused read or action goes to [onError]. Main thread only.
 */
internal class DownloadsSelection(
    private val repository: DownloadsRepository,
    private val scope: CoroutineScope,
    private val onError: (DomainError) -> Unit,
) {
    private val mutableSelected = MutableStateFlow<PersistentMap<Int, DownloadEntry>?>(null)
    val selected: StateFlow<PersistentMap<Int, DownloadEntry>?> = mutableSelected.asStateFlow()

    private var selectingAll: Job? = null

    /** Follows the list's changes until [scope] ends. */
    fun start() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { repository.changes.collect(::apply) }
    }

    /** Selects [entry], or takes it off the selection; selection mode starts with the first and ends with the last. */
    fun toggle(entry: DownloadEntry) {
        selectingAll?.cancel()
        mutableSelected.update { selected ->
            val now = selected ?: persistentMapOf()
            if (entry.fileId in now) now.removing(entry.fileId).ifEmptyNull() else now.putting(entry.fileId, entry)
        }
    }

    /** Selects every file of [filter]'s part, those not loaded yet too. */
    fun selectAll(filter: DownloadsFilter) {
        selectingAll?.cancel()
        selectingAll =
            scope.launch {
                when (val all = repository.allOf(filter)) {
                    is Outcome.Success -> mutableSelected.value = all.value.associateBy { it.fileId }.toPersistentMap()
                    is Outcome.Failure -> onError(all.error)
                }
            }
    }

    /** Ends selection mode. */
    fun clear() {
        selectingAll?.cancel()
        mutableSelected.value = null
    }

    /** Pauses or resumes the selected files that allow it; they stay selected. */
    fun setPaused(paused: Boolean) {
        val fileIds =
            mutableSelected.value
                ?.values
                ?.filter { it.canSetPaused(paused) }
                ?.map { it.fileId }
        if (fileIds.isNullOrEmpty()) return
        scope.launch { repository.setPaused(fileIds, paused).onFailure(onError) }
    }

    private fun apply(change: DownloadsChange) {
        mutableSelected.update { selected ->
            val entry = selected?.get(change.fileId)
            when {
                entry == null -> {
                    selected
                }

                change is DownloadsChange.Changed && change.completedAt == 0L -> {
                    selected.putting(entry.fileId, entry.copy(isPaused = change.isPaused))
                }

                change is DownloadsChange.Added -> {
                    selected
                }

                else -> {
                    selected.removing(entry.fileId).ifEmptyNull()
                }
            }
        }
    }
}

/** What the selection bar offers for these selected files: their ids, and whether some can be paused or resumed. */
internal fun Map<Int, DownloadEntry>.toSelectionState(): DownloadsSelectionState =
    DownloadsSelectionState(
        fileIds = keys.toImmutableSet(),
        canPause = values.any { it.canSetPaused(paused = true) },
        canResume = values.any { it.canSetPaused(paused = false) },
    )

/** Every file of [filter]'s part, newest first, read page by page. */
internal suspend fun DownloadsRepository.allOf(filter: DownloadsFilter): Outcome<List<DownloadEntry>> {
    val all = mutableListOf<DownloadEntry>()
    var offset = ""
    do {
        when (val page = page(filter, offset)) {
            is Outcome.Failure -> {
                return page
            }

            is Outcome.Success -> {
                all += page.value.entries
                offset = page.value.nextOffset
            }
        }
    } while (offset.isNotEmpty())
    return Outcome.Success(all)
}

private val DownloadsChange.fileId: Int
    get() =
        when (this) {
            is DownloadsChange.Added -> entry.fileId
            is DownloadsChange.Changed -> fileId
            is DownloadsChange.Removed -> fileId
        }

/** A download still going that is not already [paused] (or resumed). */
private fun DownloadEntry.canSetPaused(paused: Boolean) = !isCompleted && isPaused != paused

private fun <K, V> PersistentMap<K, V>.ifEmptyNull(): PersistentMap<K, V>? = takeIf { it.isNotEmpty() }
