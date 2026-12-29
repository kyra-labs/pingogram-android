package dev.kyralabs.pingogram.core.data.repository

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.data.attachment.UploadCleaner
import dev.kyralabs.pingogram.core.data.attachment.UploadFiles
import dev.kyralabs.pingogram.core.domain.model.MessageIdChange
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.file
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.pendingState
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateMessageSendFailed
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateMessageSendSucceeded
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

/** What [TdlibOutgoingMediaRepository] tells the media viewer about messages being sent, and the copies it holds. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibOutgoingMediaRepositoryTest {
    @TempDir
    lateinit var cacheDir: File

    private val client = FakeTdlibClient()
    private val files by lazy { UploadFiles { cacheDir } }

    private fun TestScope.repository(): TdlibOutgoingMediaRepository {
        val cleaner = UploadCleaner(client, files, StandardTestDispatcher(testScheduler), backgroundScope)
        runCurrent()
        return TdlibOutgoingMediaRepository(client, backgroundScope, cleaner)
    }

    @Test
    fun `the chat's messages that were sent, or could not be, come with their old and new ids`() =
        runTest {
            repository().changedIds(CHAT).test {
                client.emit(updateMessageSendSucceeded(message(10, chatId = CHAT), oldMessageId = 1))
                client.emit(updateMessageSendSucceeded(message(20, chatId = OTHER_CHAT), oldMessageId = 2))
                client.emit(updateMessageSendFailed(message(30, chatId = CHAT), oldMessageId = 3))

                assertEquals(setOf(MessageIdChange(1, 10), MessageIdChange(3, 30)), setOf(awaitItem(), awaitItem()))
            }
        }

    @Test
    fun `the copy of a photo the viewer holds stays once it is sent, until the viewer closes`() =
        runTest {
            val repository = repository()
            val copy = File(files.newUploadDirectory(), "photo.jpg").apply { writeText("data") }

            repository.hold(listOf(copy.path))
            client.emit(updateNewMessage(photoMessage(-1, copy, pendingState())))
            client.emit(updateMessageSendSucceeded(photoMessage(10, copy, state = null), oldMessageId = -1))
            runCurrent()
            assertTrue(copy.exists())

            repository.release(listOf(copy.path))
            advanceTimeBy(UploadCleaner.DELETE_GRACE + 1.milliseconds)
            runCurrent()
            assertFalse(copy.exists())
        }

    private fun photoMessage(
        id: Long,
        copy: File,
        state: TdApi.MessageSendingState?,
    ) = message(
        id = id,
        isOutgoing = true,
        sendingState = state,
        content =
            TdApiFixtures.messagePhoto(
                TdApiFixtures.photo(arrayOf(TdApiFixtures.photoSize(file = file(id = 9, localPath = copy.path)))),
            ),
    )

    private companion object {
        const val CHAT = 100L
        const val OTHER_CHAT = 200L
    }
}
