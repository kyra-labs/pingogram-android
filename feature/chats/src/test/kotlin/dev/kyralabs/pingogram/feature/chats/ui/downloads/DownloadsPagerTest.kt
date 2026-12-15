package dev.kyralabs.pingogram.feature.chats.ui.downloads

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.testing.FakeDownloadsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** [DownloadsPager] on [FakeDownloadsRepository]: pages, failures, and the list's changes in both parts. */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsPagerTest {
    private val downloads = FakeDownloadsRepository()

    private fun TestScope.pager() =
        DownloadsPager(downloads, backgroundScope).also {
            it.start()
            runCurrent()
        }

    private fun DownloadsPager.fileIds(filter: DownloadsFilter) = lists.value[filter]?.entries?.map { it.fileId }

    @Test
    fun `a part loads when asked for, page by page, newest first, with the counts`() =
        runTest {
            downloads.files = (1..60).map { entry(it) } + entry(61, completedAt = DONE)
            val pager = pager()
            assertNull(pager.lists.value[DownloadsFilter.Downloading])

            pager.load(DownloadsFilter.Downloading)
            pager.load(DownloadsFilter.Downloading)
            runCurrent()
            assertEquals((60 downTo 11).toList(), pager.fileIds(DownloadsFilter.Downloading))
            assertEquals(DownloadCounts(active = 60, completed = 1), pager.counts.value)
            assertNull(pager.lists.value[DownloadsFilter.Downloaded])

            pager.loadMore(DownloadsFilter.Downloading)
            runCurrent()
            assertEquals((60 downTo 1).toList(), pager.fileIds(DownloadsFilter.Downloading))
            assertEquals("", pager.lists.value[DownloadsFilter.Downloading]?.nextOffset)
        }

    @Test
    fun `a failed page keeps why, and loads again when asked`() =
        runTest {
            downloads.pageFailure = DomainError.Network
            val pager = pager()
            pager.load(DownloadsFilter.Downloaded)
            runCurrent()
            val failed = pager.lists.value[DownloadsFilter.Downloaded]
            assertEquals(LoadStatus.Failed to DomainError.Network, failed?.status to failed?.error)

            downloads.pageFailure = null
            downloads.files = listOf(entry(1, completedAt = DONE))
            pager.load(DownloadsFilter.Downloaded)
            runCurrent()
            assertEquals(listOf(1), pager.fileIds(DownloadsFilter.Downloaded))
            assertEquals(LoadStatus.Idle, pager.lists.value[DownloadsFilter.Downloaded]?.status)
        }

    @Test
    fun `files added, paused, finished and removed change the parts loaded, and the counts`() =
        runTest {
            downloads.files = listOf(entry(1), entry(2))
            val pager = pager()
            pager.load(DownloadsFilter.Downloading)
            pager.load(DownloadsFilter.Downloaded)
            runCurrent()

            downloads.emit(DownloadsChange.Added(entry(3), DownloadCounts(active = 3)))
            downloads.emit(DownloadsChange.Changed(1, completedAt = 0, isPaused = true, counts = DownloadCounts(2, 1)))
            downloads.emit(DownloadsChange.Changed(2, DONE, isPaused = false, counts = DownloadCounts(1, 1, 1)))
            downloads.emit(DownloadsChange.Removed(3, DownloadCounts(paused = 1, completed = 1)))
            runCurrent()

            assertEquals(listOf(1), pager.fileIds(DownloadsFilter.Downloading))
            assertEquals(
                true,
                pager.lists.value[DownloadsFilter.Downloading]
                    ?.entries
                    ?.single()
                    ?.isPaused,
            )
            assertEquals(listOf(2), pager.fileIds(DownloadsFilter.Downloaded))
            assertEquals(
                DONE,
                pager.lists.value[DownloadsFilter.Downloaded]
                    ?.entries
                    ?.single()
                    ?.completedAt,
            )
            assertEquals(DownloadCounts(paused = 1, completed = 1), pager.counts.value)
        }

    @Test
    fun `a finished file not loaded reloads Downloaded, and a part not asked for stays absent`() =
        runTest {
            val pager = pager()
            pager.load(DownloadsFilter.Downloaded)
            runCurrent()

            downloads.files = listOf(entry(9, completedAt = DONE))
            downloads.emit(DownloadsChange.Changed(9, DONE, isPaused = false, counts = DownloadCounts(completed = 1)))
            downloads.emit(DownloadsChange.Added(entry(4), DownloadCounts(active = 1, completed = 1)))
            runCurrent()

            assertEquals(listOf(9), pager.fileIds(DownloadsFilter.Downloaded))
            assertNull(pager.lists.value[DownloadsFilter.Downloading])
        }

    private fun entry(
        fileId: Int,
        completedAt: Long = 0,
    ) = DownloadEntry(
        fileId = fileId,
        chatId = 42,
        messageId = 9,
        kind = DownloadKind.Document,
        name = "File $fileId.pdf",
        mimeType = "application/pdf",
        size = 1_024,
        thumbnail = null,
        minithumbnail = null,
        addedAt = fileId.toLong(),
        completedAt = completedAt,
        isPaused = false,
    )

    private companion object {
        const val DONE = 1_700_000_000L
    }
}
