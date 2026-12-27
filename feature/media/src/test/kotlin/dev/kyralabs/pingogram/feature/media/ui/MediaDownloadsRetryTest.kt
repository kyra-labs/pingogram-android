package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FileState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** "Try again" for the shown item's file, which [MediaDownloads] otherwise asks for once. */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaDownloadsRetryTest {
    @Test
    fun `a failed download is asked for again when tried again only, and not once the file came`() =
        runTest {
            val files = FakeFileRepository().apply { onDownload = { Outcome.Failure(DomainError.Network) } }
            val errors = mutableListOf<DomainError>()
            val downloads = MediaDownloads(files, backgroundScope, errors::add)
            val missing = mapOf(FILE to FileState.NotDownloaded(size = 1, canBeDownloaded = true))

            repeat(2) {
                downloads.focus(listOf(PageFile(FILE, mayPrefetch = true)), currentIndex = 0, missing)
                runCurrent()
            }
            assertEquals(1, errors.size)

            downloads.retry(FILE, missing)
            runCurrent()
            assertEquals(2, errors.size)

            downloads.retry(FILE, mapOf(FILE to FileState.Downloaded("/photo.jpg", 1)))
            runCurrent()
            assertEquals(List(2) { "download:$FILE:Visible" }, files.calls)
        }

    private companion object {
        const val FILE = 7
    }
}
