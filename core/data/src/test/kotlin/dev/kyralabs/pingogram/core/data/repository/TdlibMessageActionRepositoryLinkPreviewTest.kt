package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ForwardOptions
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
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

    /** A message of [text] as TDLib holds it: its written links are `url` entities, then [extra] ones. */
    private fun oldMessage(
        text: String,
        vararg extra: TdApi.TextEntity,
    ) = message(
        id = MESSAGE,
        chatId = CHAT,
        content = TdApiFixtures.messageText(text, (urlEntities(text) + extra).toTypedArray()),
    )

    private fun urlEntities(text: String) =
        WRITTEN_LINK
            .findAll(text)
            .map { TdApiFixtures.textEntity(it.range.first, it.value.length, TdApi.TextEntityTypeUrl()) }
            .toList()

    private suspend fun editedWith(
        linkPreview: LinkPreviewOptions?,
        repository: TdlibMessageActionRepository = this.repository,
        old: TdApi.Message? = oldMessage(SAME_LINK),
        newText: FormattedText = text(SAME_LINK),
    ): TdApi.LinkPreviewOptions? {
        old?.let { client.on(TdApi.GetMessage::class, TdResult.Success(it)) }
        client.on(TdApi.GetTextEntities::class) { request ->
            TdResult.Success(TdApi.TextEntities(urlEntities(request.text).toTypedArray()))
        }
        client.on(TdApi.EditMessageText::class, TdResult.Success(message(id = MESSAGE, chatId = CHAT)))
        repository.editText(CHAT, MESSAGE, newText, linkPreview)
        val content = client.sentOf<TdApi.EditMessageText>().last().inputMessageContent
        return (content as TdApi.InputMessageText).linkPreviewOptions
    }

    /** [words] with the whole of [linked] opening [url]. */
    private fun behindText(
        words: String,
        linked: String,
        url: String,
    ) = FormattedText(
        words,
        persistentListOf(TextEntity(words.indexOf(linked), linked.length, TextEntityType.TextUrl(url))),
    )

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
    fun `an edit that corrects the link of a message reported as disabled sends null`() =
        runTest {
            val options =
                editedWith(
                    LinkPreviewOptions(isDisabled = true),
                    old = oldMessage("see https://exmaple.com/a"),
                    newText = text("see https://example.com/a"),
                )

            assertNull(options)
            assertEquals(listOf(MESSAGE), client.sentOf<TdApi.GetMessage>().map { it.messageId })
        }

    @Test
    fun `an edit that changes only the words around the link still sends disabled`() =
        runTest {
            val options =
                editedWith(
                    LinkPreviewOptions(isDisabled = true),
                    old = oldMessage("see https://exmaple.com/a"),
                    newText = text("look at https://exmaple.com/a now"),
                )

            assertEquals(listOf<Any>(true, "", false, false, false), options?.describe())
        }

    @Test
    fun `an edit keeps the size with a link behind text`() =
        runTest {
            val entity = TdApiFixtures.textEntity(4, 4, TdApi.TextEntityTypeTextUrl(LINK))

            val options =
                editedWith(
                    LinkPreviewOptions(url = LINK, forceLargeMedia = true),
                    old = oldMessage("see this", entity),
                    newText = behindText("read that one", "that", LINK),
                )

            assertEquals(listOf<Any>(false, LINK, false, true, false), options?.describe())
        }

    @Test
    fun `an edit keeps the size with a link typed without the scheme TDLib reports`() =
        runTest {
            val options =
                editedWith(
                    LinkPreviewOptions(url = LINK, forceSmallMedia = true),
                    old = oldMessage("see example.com/a"),
                    newText = text("see example.com/a today"),
                )

            assertEquals(listOf<Any>(false, LINK, true, false, false), options?.describe())
        }

    @Test
    fun `an edit keeps the size when TDLib reports the link in a form of its own`() =
        runTest {
            val reported = "https://www.example.org/watch?v=a"
            val options =
                editedWith(
                    LinkPreviewOptions(url = reported, forceLargeMedia = true),
                    old = oldMessage("see https://exmpl.org/a"),
                    newText = text("look at https://exmpl.org/a"),
                )

            assertEquals(listOf<Any>(false, reported, false, true, false), options?.describe())
        }

    @Test
    fun `an edit keeps the size of a link written as a bare domain`() =
        runTest {
            val bare = TdApiFixtures.textEntity(4, "example.com".length, TdApi.TextEntityTypeUrl())
            client.on(TdApi.GetMessage::class, TdResult.Success(oldMessage("see example.com", bare)))
            client.on(TdApi.GetTextEntities::class, TdResult.Success(TdApi.TextEntities(arrayOf(bare))))
            client.on(TdApi.EditMessageText::class, TdResult.Success(message(id = MESSAGE, chatId = CHAT)))

            val chosen = LinkPreviewOptions(url = "https://example.com/", forceSmallMedia = true)
            repository.editText(CHAT, MESSAGE, text("see example.com today"), chosen)

            val content = client.sentOf<TdApi.EditMessageText>().last().inputMessageContent as TdApi.InputMessageText
            val sent = content.linkPreviewOptions?.describe()
            assertEquals(listOf<Any>(false, "https://example.com/", true, false, false), sent)
        }

    @Test
    fun `a link that gets no preview before the corrected one does not keep the preview disabled`() =
        runTest {
            val options =
                editedWith(
                    LinkPreviewOptions(isDisabled = true),
                    old = oldMessage("tg://resolve?domain=a and https://exmaple.com/a"),
                    newText = text("tg://resolve?domain=a and $LINK"),
                )

            assertNull(options)
        }

    @Test
    fun `when the named link is really gone only above the text is kept`() =
        runTest {
            val options =
                editedWith(
                    LinkPreviewOptions(url = LINK, forceLargeMedia = true, showAboveText = true),
                    old = oldMessage("see $LINK"),
                    newText = text("see https://example.com/b"),
                )

            assertEquals(listOf<Any>(false, "", false, false, true), options?.describe())
        }

    @Test
    fun `a disabled preview on a message whose link is gone sends null`() =
        runTest {
            val options =
                editedWith(
                    LinkPreviewOptions(isDisabled = true),
                    old = oldMessage("see $LINK"),
                    newText = text("never mind"),
                )

            assertNull(options)
        }

    @Test
    fun `an edit that corrects the link of a scheduled message reported as disabled sends null`() =
        runTest {
            val scheduled =
                oldMessage("see https://exmaple.com/a").also {
                    it.schedulingState = TdApi.MessageSchedulingStateSendAtDate()
                }

            val options =
                editedWith(
                    LinkPreviewOptions(isDisabled = true),
                    old = scheduled,
                    newText = text("see https://example.com/a"),
                )

            assertNull(options)
        }

    @Test
    fun `when the old message cannot be read, a disabled preview is not sent`() =
        runTest {
            assertNull(editedWith(LinkPreviewOptions(isDisabled = true), old = null))
        }

    @Test
    fun `when the old message cannot be read, options naming a link still there are kept`() =
        runTest {
            val options =
                editedWith(
                    LinkPreviewOptions(url = LINK, forceLargeMedia = true),
                    old = null,
                    newText = text("see $LINK"),
                )

            assertEquals(listOf<Any>(false, LINK, false, true, false), options?.describe())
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
        const val LINK = "https://example.com/a"
        const val SAME_LINK = "see https://example.com/?utm_source=a"

        /** Enough of TDLib's `url` entities for the addresses these tests write. */
        val WRITTEN_LINK = Regex("""tg://\S+|(https?://)?(example|exmaple|exmpl)\.(com|org)/\S*""")
    }
}
