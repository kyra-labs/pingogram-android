package dev.kyralabs.pingogram.core.data.repository

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.data.attachment.FakeContentSource
import dev.kyralabs.pingogram.core.data.attachment.FakeMediaProcessor
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeComposerSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The longest caption, which `TdlibAttachmentRepository` reads from TDLib. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibCaptionLengthTest {
    @TempDir
    lateinit var cacheDir: File

    private val client = FakeTdlibClient()

    private fun TestScope.repository() =
        TdlibAttachmentRepository(
            client = client,
            files = UploadFiles { cacheDir },
            content = FakeContentSource(),
            media = FakeMediaProcessor(),
            io = StandardTestDispatcher(testScheduler),
            scope = backgroundScope,
            sendDefaults = SendDefaults(FakeComposerSettingsRepository()),
        )

    private fun answer(value: TdApi.OptionValue) = client.on(TdApi.GetOption::class, TdResult.Success(value))

    @Test
    fun `it is TDLib's option, then its changes`() =
        runTest {
            answer(TdApi.OptionValueInteger(900))

            repository().captionLengthMax.test {
                assertEquals(900, awaitItem())
                assertEquals("message_caption_length_max", client.sentOf<TdApi.GetOption>().single().name)

                client.emit(TdApi.UpdateOption("message_text_length_max", TdApi.OptionValueInteger(4_096)))
                client.emit(TdApi.UpdateOption("message_caption_length_max", TdApi.OptionValueInteger(2_048)))
                assertEquals(2_048, awaitItem())
            }
        }

    @Test
    fun `it is Telegram's usual one where TDLib has none`() =
        runTest {
            answer(TdApi.OptionValueEmpty())

            repository().captionLengthMax.test { assertEquals(1_024, awaitItem()) }
        }
}
