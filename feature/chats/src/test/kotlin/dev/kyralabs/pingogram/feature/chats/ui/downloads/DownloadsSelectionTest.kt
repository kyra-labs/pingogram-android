package dev.kyralabs.pingogram.feature.chats.ui.downloads

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import dev.kyralabs.pingogram.core.testing.FakeDownloadsRepository
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * [DownloadsSelection] on [FakeDownloadsRepository]: selection mode starting and ending, "Select all" beyond the loaded
 * page, the selected files pausing and resuming, and the list's changes keeping it current.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsSelectionTest {
    private val downloads = FakeDownloadsRepository()
    private val errors = mutableListOf<DomainError>()

    private fun TestScope.selection() =
        DownloadsSelection(downloads, backgroundScope) { errors += it }.also {
            it.start()
            runCurrent()
        }

    private val DownloadsSelection.fileIds get() = selected.value?.keys

    @Test
    fun `a long press starts selection, a tap adds or takes a file, and taking the last one ends it`() =
        runTest {
            val selection = selection()

            selection.toggle(entry(1))
            selection.toggle(entry(2))
            assertEquals(setOf(1, 2), selection.fileIds)

            selection.toggle(entry(1))
            assertEquals(setOf(2), selection.fileIds)
            selection.toggle(entry(2))
            assertNull(selection.selected.value)

            selection.toggle(entry(3))
            selection.clear()
            assertNull(selection.selected.value)
        }

    @Test
    fun `select all takes every file of the part, beyond the first page, and a failed read is a snackbar`() =
        runTest {
            val count = DownloadsRepository.PAGE_SIZE + 10
            downloads.files = (1..count).map { entry(it) } + entry(500, completedAt = DONE)
            val selection = selection()

            selection.selectAll(DownloadsFilter.Downloading)
            runCurrent()
            assertEquals((1..count).toSet(), selection.fileIds)

            selection.clear()
            downloads.pageFailure = DomainError.NotFound
            selection.selectAll(DownloadsFilter.Downloaded)
            runCurrent()
            assertNull(selection.selected.value)
            assertEquals(listOf(DomainError.NotFound), errors)
        }

    @Test
    fun `the selected files pause and resume where they allow it, and stay selected`() =
        runTest {
            downloads.files = listOf(entry(1), entry(2, paused = true), entry(3, completedAt = DONE))
            val selection = selection()
            downloads.files.forEach(selection::toggle)
            assertEquals(DownloadsSelectionState(persistentSetOf(1, 2, 3), true, true), selection.state)

            selection.setPaused(true)
            runCurrent()
            assertEquals(listOf(true, true, false), downloads.files.map { it.isPaused })
            assertEquals(DownloadsSelectionState(persistentSetOf(1, 2, 3), false, true), selection.state)

            selection.setPaused(false)
            runCurrent()
            assertEquals(listOf(false, false, false), downloads.files.map { it.isPaused })
            assertEquals(setOf(1, 2, 3), selection.fileIds)
        }

    @Test
    fun `a file removed or finished leaves the selection, and the selection ends with the last`() =
        runTest {
            val selection = selection()
            selection.toggle(entry(1))
            selection.toggle(entry(2))

            downloads.emit(DownloadsChange.Changed(1, completedAt = DONE, isPaused = false, downloads.counts))
            runCurrent()
            assertEquals(setOf(2), selection.fileIds)

            downloads.emit(DownloadsChange.Added(entry(4), downloads.counts))
            downloads.emit(DownloadsChange.Removed(2, downloads.counts))
            runCurrent()
            assertNull(selection.selected.value)
        }

    private val DownloadsSelection.state get() = selected.value?.toSelectionState()

    private fun entry(
        fileId: Int,
        completedAt: Long = 0,
        paused: Boolean = false,
    ) = DownloadEntry(
        fileId = fileId,
        chatId = CHAT,
        messageId = fileId.toLong(),
        kind = DownloadKind.Document,
        name = "File $fileId.pdf",
        mimeType = "application/pdf",
        size = 1_024,
        thumbnail = null,
        minithumbnail = null,
        addedAt = fileId.toLong(),
        completedAt = completedAt,
        isPaused = paused,
    )

    private companion object {
        const val CHAT = 42L
        const val DONE = 1_700_000_000L
    }
}
