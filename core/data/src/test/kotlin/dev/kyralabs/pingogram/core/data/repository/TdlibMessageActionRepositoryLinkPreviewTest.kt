package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ForwardOptions
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeCleanLinksRepository
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.message
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.messages
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The link preview options [TdlibMessageActionRepository] sends with an edit and with a forward's comment. */
class TdlibMessageActionRepositoryLinkPreviewTest {
    private val client = FakeTdlibClient()
    private val settings = FakeLinkPreviewSettingsRepository()
    private val repository =
        TdlibMessageActionRepository(client, linkPreviews = SecretChatLinkPreviews(client, settings))

    private fun text(text: String) = FormattedText(text, persistentListOf())

    private suspend fun editedWith(
        linkPreview: LinkPreviewOptions?,
        repository: TdlibMessageActionRepository = this.repository,
    ): TdApi.LinkPreviewOptions? {
        client.on(TdApi.EditMessageText::class, TdResult.Success(message(id = MESSAGE, chatId = CHAT)))
        repository.editText(CHAT, MESSAGE, text("see https://example.com/?utm_source=a"), linkPreview)
        val content = client.sentOf<TdApi.EditMessageText>().last().inputMessageContent
        return (content as TdApi.InputMessageText).linkPreviewOptions
    }

    private suspend fun commentOptions(type: TdApi.ChatType): TdApi.LinkPreviewOptions? {
        client.on(TdApi.GetChat::class, TdResult.Success(TdApiFixtures.chat(id = TARGET, type = type)))
        client.on(TdApi.SendMessage::class, TdResult.Success(message(id = 1, chatId = TARGET)))
        client.on(TdApi.ForwardMessages::class, TdResult.Success(messages(message(id = 2, chatId = TARGET))))
        repository.forward(CHAT, listOf(MESSAGE), TARGET, text("https://example.com/"), ForwardOptions())
        val content = client.sentOf<TdApi.SendMessage>().last().inputMessageContent
        return (content as TdApi.InputMessageText).linkPreviewOptions
    }

    private fun TdApi.LinkPreviewOptions.describe() =
        listOf<Any>(isDisabled, url, forceSmallMedia, forceLargeMedia, showAboveText)

    @Test
    fun `editing a message whose sender removed the preview keeps it removed`() =
        runTest {
            val options = editedWith(LinkPreviewOptions(isDisabled = true))

            assertEquals(true, options?.isDisabled)
        }

    @Test
    fun `an edit keeps the preview's place and size`() =
        runTest {
            val options = editedWith(LinkPreviewOptions(forceSmallMedia = true, showAboveText = true))

            assertEquals(listOf<Any>(false, "", true, false, true), options?.describe())
        }

    @Test
    fun `an edit without options leaves the preview to TDLib`() =
        runTest {
            assertNull(editedWith(null))
        }

    @Test
    fun `with link cleaning on, the preview's link is cleaned like the text's`() =
        runTest {
            val cleaning = TdlibMessageActionRepository(client, OutgoingLinkCleaner(FakeCleanLinksRepository()))

            val options = editedWith(LinkPreviewOptions(url = "https://example.com/?utm_source=a"), cleaning)

            assertEquals("https://example.com/", options?.url)
        }

    @Test
    fun `without link cleaning, the preview's link goes as it is`() =
        runTest {
            val options = editedWith(LinkPreviewOptions(url = "https://example.com/?utm_source=a"))

            assertEquals("https://example.com/?utm_source=a", options?.url)
        }

    @Test
    fun `a comment forwarded into a secret chat makes no preview until the user allows them`() =
        runTest {
            val secret = TdApi.ChatTypeSecret(3, 42)

            assertEquals(true, commentOptions(secret)?.isDisabled)

            settings.setSecretChatPreviews(true)
            assertNull(commentOptions(secret))
        }

    @Test
    fun `a comment forwarded into another chat keeps TDLib's default`() =
        runTest {
            assertNull(commentOptions(TdApi.ChatTypePrivate(42)))
        }

    private companion object {
        const val CHAT = 100L
        const val TARGET = 200L
        const val MESSAGE = 10L
    }
}
