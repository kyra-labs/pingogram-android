package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ForwardOptions
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeCleanLinksRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The comment [TdlibMessageActionRepository] sends with a forward loses its links' tracking as any sent text does. */
class ForwardCommentLinksTest {
    private val client = FakeTdlibClient()
    private val cleanLinks = FakeCleanLinksRepository()
    private val repository = TdlibMessageActionRepository(client, OutgoingLinkCleaner(cleanLinks))

    private suspend fun sentComment(): String {
        client.on(TdApi.SendMessage::class, TdResult.Success(message(id = 1, chatId = TARGET)))
        client.on(TdApi.ForwardMessages::class, TdResult.Success(messages(message(id = 2, chatId = TARGET))))
        repository.forward(CHAT, listOf(MESSAGE), TARGET, FormattedText(TRACKED, persistentListOf()), ForwardOptions())
        val content = client.sentOf<TdApi.SendMessage>().single().inputMessageContent
        return (content as TdApi.InputMessageText).text.text
    }

    @Test
    fun `with link cleaning on, a forward's comment is sent without its links' tracking`() =
        runTest {
            assertEquals("see https://example.com/", sentComment())
        }

    @Test
    fun `with link cleaning off, a forward's comment is sent as written`() =
        runTest {
            cleanLinks.setEnabled(false)

            assertEquals(TRACKED, sentComment())
        }

    private companion object {
        const val CHAT = 10L
        const val TARGET = 20L
        const val MESSAGE = 5L
        const val TRACKED = "see https://example.com/?utm_source=a"
    }
}
