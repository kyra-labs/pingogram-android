package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.data.attachment.FakeContentSource
import dev.kyralabs.pingogram.core.data.attachment.FakeMediaProcessor
import dev.kyralabs.pingogram.core.data.attachment.NamedFiles
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** What TDLib calls downloaded after [TdlibAttachmentRepository.editMedia] put a file in place of a message's own. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReplacedFileTest {
    @TempDir
    lateinit var cacheDir: File

    @Test
    fun `TDLib calls no replaced file downloaded once its copy is deleted`() =
        runTest {
            val client = FakeTdlibClient()
            val named = NamedFiles(client)
            val files = UploadFiles { cacheDir }
            val copy = File(files.newUploadDirectory(), "report.pdf").apply { writeText("data") }
            client.on(TdApi.EditMessageMedia::class) {
                // TDLib takes the copy as the message's file before it answers.
                named.uploaded(MESSAGE, copy)
                TdResult.Success(message(id = MESSAGE, chatId = CHAT))
            }
            val repository =
                TdlibAttachmentRepository(
                    client = client,
                    files = files,
                    content = FakeContentSource(),
                    media = FakeMediaProcessor(),
                    io = StandardTestDispatcher(testScheduler),
                    scope = backgroundScope,
                )

            val document = Attachment.Document(copy.path, 4, copy.name, "application/pdf")
            repository.editMedia(CHAT, MESSAGE, document, FormattedText("", persistentListOf()))
            runCurrent()

            assertFalse(copy.exists())
            assertEquals(emptySet<Long>(), named.missing())
        }

    private companion object {
        const val CHAT = 100L
        const val MESSAGE = 9L
    }
}
