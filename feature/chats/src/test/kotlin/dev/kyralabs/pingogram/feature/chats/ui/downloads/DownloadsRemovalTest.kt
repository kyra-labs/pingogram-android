package dev.kyralabs.pingogram.feature.chats.ui.downloads

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.repository.DownloadsRepository
import dev.kyralabs.pingogram.core.testing.FakeDownloadsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * [DownloadsRemoval] on [FakeDownloadsRepository]: what each dialog says (how many files, how much of them is on the
 * phone), what confirming does to the list and the phone, the snackbar's figures, and a dismissal or refusal.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsRemovalTest {
    private val downloads = FakeDownloadsRepository()
    private val done = mutableListOf<DownloadsEffect.Removed>()
    private val errors = mutableListOf<DomainError>()

    private class Page(
        val selection: DownloadsSelection,
        val removal: DownloadsRemoval,
    )

    private fun TestScope.page(): Page {
        val selection = DownloadsSelection(downloads, backgroundScope) { errors += it }.also { it.start() }
        val removal = DownloadsRemoval(downloads, backgroundScope, selection, { done += it }, { errors += it })
        runCurrent()
        return Page(selection, removal)
    }

    @Test
    fun `removing the selected files asks with their size on the phone, the loaded ones' as they are now`() =
        runTest {
            downloads.files = listOf(entry(1, onPhone = 1_000), entry(2, onPhone = 300, completedAt = DONE))
            val page = page()
            downloads.files.forEach(page.selection::toggle)

            page.removal.askRemoveSelected(deleteFromPhone = false, states = mapOf(1 to downloading(2_500)))
            assertEquals(DownloadsConfirm.Selected(2, 2_800, deleteFromPhone = false), page.removal.confirm.value)

            page.removal.confirm()
            runCurrent()
            assertNull(page.removal.confirm.value)
            assertEquals(emptyList<DownloadEntry>(), downloads.files)
            assertEquals(emptyList<Int>(), downloads.deleted)
            assertEquals(listOf(DownloadsEffect.Removed(2, freedBytes = null)), done)
            assertNull(page.selection.selected.value)
        }

    @Test
    fun `deleting the selected files from the phone frees their space and says how much`() =
        runTest {
            downloads.files = listOf(entry(1, onPhone = 700), entry(2, onPhone = 300), entry(3, onPhone = 50))
            val page = page()
            page.selection.toggle(downloads.files[0])
            page.selection.toggle(downloads.files[1])

            page.removal.askRemoveSelected(deleteFromPhone = true, states = emptyMap())
            page.removal.confirm()
            runCurrent()

            assertEquals(listOf(1, 2), downloads.deleted)
            assertEquals(listOf(3), downloads.files.map { it.fileId })
            assertEquals(listOf(DownloadsEffect.Removed(2, freedBytes = 1_000)), done)
        }

    @Test
    fun `clear downloaded counts every downloaded file, offers the choice, and does the one chosen`() =
        runTest {
            val count = DownloadsRepository.PAGE_SIZE + 5
            val downloaded = (1..count).map { entry(it, onPhone = 10, completedAt = DONE) }
            downloads.files = downloaded + entry(500, onPhone = 1_000)
            val page = page()

            page.removal.askClearDownloaded()
            runCurrent()
            assertEquals(DownloadsConfirm.ClearDownloaded(count, count * 10L), page.removal.confirm.value)

            page.removal.choose(deleteFromPhone = true)
            assertEquals(
                true,
                page.removal.confirm.value
                    ?.deleteFromPhone,
            )
            page.removal.confirm()
            runCurrent()

            assertEquals(listOf(500), downloads.files.map { it.fileId })
            assertEquals((1..count).toList(), downloads.deleted)
            assertEquals(listOf(DownloadsEffect.Removed(count, freedBytes = count * 10L)), done)
        }

    @Test
    fun `nothing to clear asks nothing, a dismissal changes nothing, and a refusal is a snackbar`() =
        runTest {
            downloads.files = listOf(entry(1, onPhone = 10))
            val page = page()

            page.removal.askClearDownloaded()
            runCurrent()
            assertNull(page.removal.confirm.value)

            page.selection.toggle(downloads.files[0])
            page.removal.askRemoveSelected(deleteFromPhone = true, states = emptyMap())
            page.removal.dismiss()
            page.removal.confirm()
            runCurrent()
            assertEquals(listOf(1), downloads.files.map { it.fileId })

            downloads.failure = DomainError.NotFound
            page.removal.askRemoveSelected(deleteFromPhone = false, states = emptyMap())
            page.removal.confirm()
            runCurrent()
            assertEquals(listOf(DomainError.NotFound), errors)
            assertEquals(
                setOf(1),
                page.selection.selected.value
                    ?.keys,
            )
            assertEquals(emptyList<DownloadsEffect.Removed>(), done)
        }

    @Test
    fun `a row's file is asked about and deleted on its own, the selection staying`() =
        runTest {
            downloads.files = listOf(entry(1, onPhone = 100), entry(2, onPhone = 300))
            val page = page()
            page.selection.toggle(downloads.files[1])
            val row = DownloadRow(downloads.files[0], chatTitle = "", state = downloading(2_500), finished = "")

            page.removal.askRemove(row, deleteFromPhone = true)
            assertEquals(DownloadsConfirm.Selected(1, 2_500, deleteFromPhone = true), page.removal.confirm.value)
            page.removal.confirm()
            runCurrent()

            assertEquals(listOf(1), downloads.deleted)
            assertEquals(listOf(DownloadsEffect.Removed(1, freedBytes = 2_500)), done)
            assertEquals(
                setOf(2),
                page.selection.selected.value
                    ?.keys,
            )
        }

    private fun downloading(downloadedSize: Long) = FileState.Downloading(downloadedSize, 4_000, isActive = true)

    private fun entry(
        fileId: Int,
        onPhone: Long,
        completedAt: Long = 0,
    ) = DownloadEntry(
        fileId = fileId,
        chatId = CHAT,
        messageId = fileId.toLong(),
        kind = DownloadKind.Document,
        name = "File $fileId.pdf",
        mimeType = "application/pdf",
        size = 4_000,
        onPhone = onPhone,
        thumbnail = null,
        minithumbnail = null,
        addedAt = fileId.toLong(),
        completedAt = completedAt,
        isPaused = false,
    )

    private companion object {
        const val CHAT = 42L
        const val DONE = 1_700_000_000L
    }
}
