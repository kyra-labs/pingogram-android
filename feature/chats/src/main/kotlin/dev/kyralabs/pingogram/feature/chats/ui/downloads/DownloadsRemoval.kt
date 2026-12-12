package dev.kyralabs.pingogram.feature.chats.ui.downloads

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * "Remove from downloads", "Delete from phone" and "Clear downloaded" on the Downloads page (`docs/DESIGN_SYSTEM.md`
 * §6 "Downloads", Removing and deleting), for `DownloadsViewModel`, in [scope]: each asks first ([confirm]), saying
 * how many files and how much of them is on the phone; once done, [onDone] has the snackbar's figures.
 *
 * Removing only takes files off TDLib's list; deleting also frees their space, a running download stopping. Either
 * way they stay in their chats. A refusal goes to [onError].
 */
internal class DownloadsRemoval(
    private val repository: DownloadsRepository,
    private val scope: CoroutineScope,
    private val selection: DownloadsSelection,
    private val onDone: (DownloadsEffect.Removed) -> Unit,
    private val onError: (DomainError) -> Unit,
) {
    private val mutableConfirm = MutableStateFlow<DownloadsConfirm?>(null)

    /** The dialog asking first, null while none shows. */
    val confirm: StateFlow<DownloadsConfirm?> = mutableConfirm.asStateFlow()

    /** The files the dialog asks about, and whether they are the selection, which ends once they are gone. */
    private var askedFiles: List<Int> = emptyList()
    private var askedSelection = false

    /**
     * Asks to remove the selected files from the list, or with [deleteFromPhone] to delete them from the phone too;
     * [states] are the loaded rows' files, whose sizes on the phone are newer than the list's.
     */
    fun askRemoveSelected(
        deleteFromPhone: Boolean,
        states: Map<Int, FileState?>,
    ) {
        val selected = selection.selected.value?.values ?: return
        ask(selected, deleteFromPhone, states, isSelection = true)
    }

    /** Asks to remove one file ([row]), a screen reader's action on its row, as [askRemoveSelected] does. */
    fun askRemove(
        row: DownloadRow,
        deleteFromPhone: Boolean,
    ) {
        ask(listOf(row.entry), deleteFromPhone, mapOf(row.fileId to row.state), isSelection = false)
    }

    private fun ask(
        entries: Collection<DownloadEntry>,
        deleteFromPhone: Boolean,
        states: Map<Int, FileState?>,
        isSelection: Boolean,
    ) {
        askedFiles = entries.map { it.fileId }
        askedSelection = isSelection
        val bytes = entries.sumOf { it.bytesOnPhone(states[it.fileId]) }
        mutableConfirm.value = DownloadsConfirm.Selected(entries.size, bytes, deleteFromPhone)
    }

    /** Asks to clear every downloaded file, reading the list for their count and size; Remove chosen at first. */
    fun askClearDownloaded() {
        scope.launch {
            when (val all = repository.allOf(DownloadsFilter.Downloaded)) {
                is Outcome.Success -> {
                    val bytes = all.value.sumOf { it.bytesOnPhone(state = null) }
                    if (all.value.isNotEmpty()) {
                        mutableConfirm.value = DownloadsConfirm.ClearDownloaded(all.value.size, bytes)
                    }
                }

                is Outcome.Failure -> {
                    onError(all.error)
                }
            }
        }
    }

    /** "Clear downloaded"'s choice: delete from the phone too, or only remove. */
    fun choose(deleteFromPhone: Boolean) {
        mutableConfirm.update { asked ->
            (asked as? DownloadsConfirm.ClearDownloaded)?.copy(deleteFromPhone = deleteFromPhone) ?: asked
        }
    }

    /** The dialog's confirm button: does what it asked; the selection ends once its files are gone. */
    fun confirm() {
        val asked = mutableConfirm.value ?: return
        mutableConfirm.value = null
        val fileIds = askedFiles
        val endsSelection = askedSelection
        scope.launch {
            val outcome =
                when (asked) {
                    is DownloadsConfirm.Selected -> repository.remove(fileIds, asked.deleteFromPhone)
                    is DownloadsConfirm.ClearDownloaded -> repository.clearDownloaded(asked.deleteFromPhone)
                }
            when (outcome) {
                is Outcome.Success -> {
                    if (asked is DownloadsConfirm.Selected && endsSelection) selection.clear()
                    val freed = asked.bytes.takeIf { asked.deleteFromPhone }
                    onDone(DownloadsEffect.Removed(asked.count, freedBytes = freed))
                }

                is Outcome.Failure -> {
                    onError(outcome.error)
                }
            }
        }
    }

    /** The dialog was dismissed: nothing changes. */
    fun dismiss() {
        mutableConfirm.value = null
    }
}

/** How much of this file is on the phone: as its [state] says where it is known, else as the list said. */
private fun DownloadEntry.bytesOnPhone(state: FileState?): Long =
    when (state) {
        is FileState.Downloading -> state.downloadedSize
        is FileState.Downloaded -> state.size
        is FileState.NotDownloaded -> 0
        null -> onPhone
    }
