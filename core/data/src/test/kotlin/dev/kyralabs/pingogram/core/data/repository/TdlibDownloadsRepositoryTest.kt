package dev.kyralabs.pingogram.core.data.repository

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DownloadCounts
import dev.kyralabs.pingogram.core.domain.model.DownloadEntry
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.DownloadsChange
import dev.kyralabs.pingogram.core.domain.model.DownloadsFilter
import dev.kyralabs.pingogram.core.domain.model.DownloadsPage
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.document
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.file
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageDocument
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messagePhoto
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageText
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageVideo
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messageVoiceNote
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.photo
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.photoSize
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.thumbnail
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateFile
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.video
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** [TdlibDownloadsRepository] on a [FakeTdlibClient]: the search, each kind of file, the updates and every write. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibDownloadsRepositoryTest {
    private val client = FakeTdlibClient()

    /** The repository under test: one per test, made in the test's scope. */
    private var made: TdlibDownloadsRepository? = null

    /** The user's transfers the repository adds to: one per test, following TDLib's updates once the test runs. */
    private var transfers: TdlibTransferRepository? = null

    private fun TestScope.transfers() =
        transfers ?: TdlibTransferRepository(client, backgroundScope).also {
            transfers = it
            runCurrent()
        }

    private fun TestScope.repository() =
        made ?: TdlibDownloadsRepository(client, transfers(), backgroundScope).also { made = it }

    private val counts = TdApi.DownloadedFileCounts(2, 1, 14)

    private fun download(
        fileId: Int,
        content: TdApi.MessageContent,
        completeDate: Int = 0,
        isPaused: Boolean = false,
    ) = TdApi.FileDownload(
        fileId,
        message(id = 9, chatId = 42, content = content),
        1_700_000_100,
        completeDate,
        isPaused,
    )

    private fun answer(
        vararg files: TdApi.FileDownload,
        next: String = "",
    ) = client.on(
        TdApi.SearchFileDownloads::class,
        TdResult.Success(TdApi.FoundFileDownloads(counts, arrayOf(*files), next)),
    )

    private fun Outcome<DownloadsPage>.page() = (this as Outcome.Success).value

    private fun ok() = TdResult.Success(TdApi.Ok())

    @Test
    fun `Downloading searches the active and paused files, Downloaded the completed ones, from the offset`() =
        runTest {
            answer()

            repository().page(DownloadsFilter.Downloading, offset = "abc", limit = 30)
            repository().page(DownloadsFilter.Downloaded)

            val (downloading, downloaded) = client.sentOf<TdApi.SearchFileDownloads>()
            assertEquals(listOf("", "abc", "30"), listOf(downloading.query, downloading.offset, "${downloading.limit}"))
            assertEquals(true to false, downloading.onlyActive to downloading.onlyCompleted)
            assertEquals(false to true, downloaded.onlyActive to downloaded.onlyCompleted)
        }

    @Test
    fun `a page holds each file with its message, name, sizes and dates, the counts and the next offset`() =
        runTest {
            val pdf =
                document(fileName = "Report.pdf", file = file(id = 40, size = 4_500_000, downloadedSize = 4_500_000))
            answer(download(40, messageDocument(pdf), completeDate = 1_700_000_200), next = "next")

            val page = repository().page(DownloadsFilter.Downloaded).page()

            val entry =
                DownloadEntry(
                    fileId = 40,
                    chatId = 42,
                    messageId = 9,
                    kind = DownloadKind.Document,
                    name = "Report.pdf",
                    mimeType = "application/pdf",
                    size = 4_500_000,
                    onPhone = 4_500_000,
                    thumbnail = null,
                    minithumbnail = null,
                    addedAt = 1_700_000_100,
                    completedAt = 1_700_000_200,
                    isPaused = false,
                )
            assertEquals(listOf(entry), page.entries)
            assertEquals(DownloadCounts(active = 1, paused = 1, completed = 14), page.counts)
            assertEquals("next", page.nextOffset)
        }

    @Test
    fun `every download paused leaves none active, as TDLib's active count includes the paused`() =
        runTest {
            val repository = repository()
            repository.changes.test {
                client.emit(TdApi.UpdateFileDownload(40, 0, true, TdApi.DownloadedFileCounts(3, 3, 0)))

                assertEquals(DownloadCounts(active = 0, paused = 3, completed = 0), awaitItem().counts)
            }
        }

    @Test
    fun `a photo is any of its sizes, shown by a sharp one, and videos and voice messages carry their own`() =
        runTest {
            answer(
                download(11, messagePhoto(), isPaused = true),
                download(21, messageVideo()),
                download(30, messageVoiceNote()),
            )

            val (photo, video, voice) = repository().page(DownloadsFilter.Downloading).page().entries

            assertEquals(DownloadKind.Photo to "image/jpeg", photo.kind to photo.mimeType)
            assertEquals(FileRef(10, 1_024), photo.thumbnail)
            assertEquals(Minithumbnail(40, 30, byteArrayOf(1, 2, 3)), photo.minithumbnail)
            assertEquals(true, photo.isPaused)
            assertEquals(DownloadKind.Video to "video.mp4", video.kind to video.name)
            assertEquals(5_000_000L, video.size)
            assertEquals(FileRef(20, 1_024), video.thumbnail)
            assertEquals(DownloadKind.VoiceNote to "audio/ogg", voice.kind to voice.mimeType)
            assertEquals("", voice.name)
            assertNull(voice.thumbnail)
        }

    @Test
    fun `a photo is shown by a size that covers the row, never one too small to be sharp`() =
        runTest {
            val sizes =
                arrayOf(
                    photoSize("s", 90, 67, file(id = 9)),
                    photoSize("m", 320, 240, file(id = 10)),
                    photoSize("x", 800, 600, file(id = 11)),
                )
            val tiny = arrayOf(photoSize("s", 90, 67, file(id = 9)), photoSize("m", 120, 90, file(id = 12)))
            answer(download(11, messagePhoto(photo(sizes))), download(9, messagePhoto(photo(tiny))))

            val (photo, small) = repository().page(DownloadsFilter.Downloading).page().entries

            assertEquals(10, photo.thumbnail?.id)
            assertEquals(12, small.thumbnail?.id)
        }

    @Test
    fun `a thumbnail that is a video is left to the minithumbnail`() =
        runTest {
            val clip = thumbnail(format = TdApi.ThumbnailFormatMpeg4())
            answer(download(21, messageVideo(video(thumbnail = clip))))

            val video =
                repository()
                    .page(DownloadsFilter.Downloading)
                    .page()
                    .entries
                    .single()

            assertNull(video.thumbnail)
            assertEquals(Minithumbnail(40, 30, byteArrayOf(1, 2, 3)), video.minithumbnail)
        }

    @Test
    fun `a file its message no longer holds is left out`() =
        runTest {
            answer(download(40, messageText()), download(99, messageDocument()))

            assertEquals(emptyList<DownloadEntry>(), repository().page(DownloadsFilter.Downloaded).page().entries)
        }

    @Test
    fun `a failed search fails the page`() =
        runTest {
            client.on(TdApi.SearchFileDownloads::class, TdResult.Failure(TdError(400, "SOMETHING")))

            assertEquals(Outcome.Failure::class, repository().page(DownloadsFilter.Downloading)::class)
        }

    @Test
    fun `files added, changed and removed change the list, with the counts after each`() =
        runTest {
            repository().changes.test {
                client.emit(TdApi.UpdateFileAddedToDownloads(download(40, messageDocument()), counts))
                client.emit(TdApi.UpdateFileAddedToDownloads(download(40, messageText()), counts))
                client.emit(TdApi.UpdateFileDownload(40, 1_700_000_300, false, counts))
                client.emit(TdApi.UpdateFileRemovedFromDownloads(40, TdApi.DownloadedFileCounts(0, 0, 0)))

                val added = awaitItem() as DownloadsChange.Added
                assertEquals(40 to DownloadCounts(1, 1, 14), added.entry.fileId to added.counts)
                assertEquals(DownloadsChange.Changed(40, 1_700_000_300, false, DownloadCounts(1, 1, 14)), awaitItem())
                assertEquals(DownloadsChange.Removed(40, DownloadCounts()), awaitItem())
                expectNoEvents()
            }
        }

    @Test
    fun `adding puts the file on the list with its message at the user's priority`() =
        runTest {
            client.on(TdApi.AddFileToDownloads::class, TdResult.Success(file(id = 40)))

            assertEquals(Outcome.Success(Unit), repository().add(fileId = 40, chatId = 42, messageId = 9))

            val request = client.sentOf<TdApi.AddFileToDownloads>().single()
            assertEquals(40 to 32, request.fileId to request.priority)
            assertEquals(42L to 9L, request.chatId to request.messageId)
        }

    @Test
    fun `pausing asks for every file and fails with a refusal after trying them all`() =
        runTest {
            client.on(TdApi.ToggleDownloadIsPaused::class) { request ->
                if (request.fileId == 1) TdResult.Failure(TdError(400, "FILE_NOT_FOUND")) else ok()
            }

            val outcome = repository().setPaused(listOf(1, 2), paused = true)

            assertEquals(Outcome.Failure::class, outcome::class)
            assertEquals(
                listOf(1 to true, 2 to true),
                client.sentOf<TdApi.ToggleDownloadIsPaused>().map { it.fileId to it.isPaused },
            )
        }

    @Test
    fun `removing deletes from the phone only when asked, clearing takes the downloaded files, pausing all all`() =
        runTest {
            client.on(TdApi.RemoveFileFromDownloads::class, ok())
            client.on(TdApi.RemoveAllFilesFromDownloads::class, ok())
            client.on(TdApi.ToggleAllDownloadsArePaused::class, ok())
            answer()

            repository().remove(listOf(1), deleteFromPhone = false)
            repository().remove(listOf(2), deleteFromPhone = true)
            repository().clearDownloaded(deleteFromPhone = true)
            assertEquals(Outcome.Success(Unit), repository().setAllPaused(paused = false))

            assertEquals(
                listOf(1 to false, 2 to true),
                client.sentOf<TdApi.RemoveFileFromDownloads>().map { it.fileId to it.deleteFromCache },
            )
            val clear = client.sentOf<TdApi.RemoveAllFilesFromDownloads>().single()
            assertEquals(false to true, clear.onlyActive to clear.onlyCompleted)
            assertEquals(true, clear.deleteFromCache)
            assertEquals(false, client.sentOf<TdApi.ToggleAllDownloadsArePaused>().single().arePaused)
        }

    @Test
    fun `a file added or resumed is one of the user's transfers until its download stops, a paused one is not`() =
        runTest {
            client.on(TdApi.AddFileToDownloads::class) { request ->
                TdResult.Success(file(id = request.fileId, isDownloadingActive = true))
            }
            client.on(TdApi.ToggleDownloadIsPaused::class, ok())
            val transfers = transfers()

            repository().add(fileId = 40, chatId = 42, messageId = 9)
            repository().setPaused(listOf(41), paused = false)
            repository().setPaused(listOf(43), paused = true)
            runCurrent()
            assertEquals(2, transfers.transfers.value.downloads)

            client.emit(updateFile(file(id = 40, isDownloadingActive = false)))
            runCurrent()
            assertEquals(listOf(41), listOf(40, 41, 43).filter(transfers::isDownloading))
        }

    @Test
    fun `resuming all follows the paused files of every page from before TDLib resumes them, a refusal none`() =
        runTest {
            client.on(TdApi.SearchFileDownloads::class) { request ->
                val first = request.offset.isEmpty()
                val files =
                    if (first) {
                        arrayOf(download(1, messagePhoto(), isPaused = true), download(2, messageVideo()))
                    } else {
                        arrayOf(download(3, messageVideo(), isPaused = true))
                    }
                TdResult.Success(TdApi.FoundFileDownloads(counts, files, if (first) "next" else ""))
            }
            val transfers = transfers()
            var followedWhenResumed = emptyList<Int>()
            client.on(TdApi.ToggleAllDownloadsArePaused::class) {
                followedWhenResumed = listOf(1, 2, 3).filter(transfers::isDownloading)
                ok()
            }

            assertEquals(Outcome.Success(Unit), repository().setAllPaused(paused = false))
            assertEquals(listOf(1, 3), followedWhenResumed)
            assertEquals(listOf(true), client.sentOf<TdApi.SearchFileDownloads>().map { it.onlyActive }.distinct())

            client.on(TdApi.ToggleDownloadIsPaused::class, TdResult.Failure(TdError(400, "FILE_NOT_FOUND")))
            repository().setPaused(listOf(5), paused = false)
            assertFalse(transfers.isDownloading(5))
        }
}
