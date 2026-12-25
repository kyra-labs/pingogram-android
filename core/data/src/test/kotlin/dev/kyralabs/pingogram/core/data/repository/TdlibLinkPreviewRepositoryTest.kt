package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeCleanLinksRepository
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TdlibLinkPreviewRepositoryTest {
    private val client = FakeTdlibClient()
    private val settings = FakeLinkPreviewSettingsRepository()
    private val cleanLinks = FakeCleanLinksRepository()
    private val repository =
        TdlibLinkPreviewRepository(
            client,
            OutgoingLinkCleaner(cleanLinks),
            SecretChatLinkPreviews(client, settings),
        )

    private fun text(text: String) = FormattedText(text, persistentListOf())

    /** [words] with the whole of [linked] opening [url]. */
    private fun behindText(
        words: String,
        linked: String,
        url: String,
    ) = FormattedText(
        words,
        persistentListOf(TextEntity(words.indexOf(linked), linked.length, TextEntityType.TextUrl(url))),
    )

    private fun answerPreview() = client.on(TdApi.GetLinkPreview::class, TdResult.Success(TdApiFixtures.linkPreview()))

    /** Answers `getTextEntities` with a `url` entity for each written link. */
    private fun answerEntities() =
        client.on(TdApi.GetTextEntities::class) { request ->
            val entities =
                WRITTEN_LINK.findAll(request.text).map {
                    TdApiFixtures.textEntity(it.range.first, it.value.length, TdApi.TextEntityTypeUrl())
                }
            TdResult.Success(TdApi.TextEntities(entities.toList().toTypedArray()))
        }

    private suspend fun preview(
        text: FormattedText = text(LINK),
        options: LinkPreviewOptions? = null,
    ): Outcome<LinkPreview?> {
        answerEntities()
        return repository.preview(CHAT, text, options)
    }

    private fun asked() = client.sentOf<TdApi.GetLinkPreview>()

    private suspend fun firstLink(text: FormattedText): String? {
        answerEntities()
        return repository.firstLink(text)
    }

    @Test
    fun `the preview is asked without tracking parameters while their removal is on`() =
        runTest {
            answerPreview()

            preview(text("see $TRACKED_LINK"))

            assertEquals(LINK, asked().single().text.text)
        }

    @Test
    fun `only the link goes to Telegram, never the words around it`() =
        runTest {
            answerPreview()
            cleanLinks.setEnabled(false)

            preview(text("my secret plan $LINK is here"))

            val sent = asked().single().text
            assertEquals(LINK, sent.text)
            assertEquals(0, sent.entities.size)
        }

    @Test
    fun `a text without a link asks Telegram nothing`() =
        runTest {
            answerPreview()

            assertEquals(Outcome.Success(null), preview(text("no link here")))
            assertEquals(emptyList<TdApi.GetLinkPreview>(), asked())
        }

    @Test
    fun `the preview is asked for the text as written while tracking removal is off`() =
        runTest {
            answerPreview()
            cleanLinks.setEnabled(false)

            preview(text("see $TRACKED_LINK"))

            assertEquals(TRACKED_LINK, asked().single().text.text)
        }

    @Test
    fun `TDLib's answer is mapped`() =
        runTest {
            answerPreview()

            val preview = (preview() as Outcome.Success).value

            assertEquals(
                listOf("https://example.org/article", "Example", "Example article"),
                listOf(preview?.url, preview?.siteName, preview?.title),
            )
        }

    @Test
    fun `TDLib's 404 means there is no preview`() =
        runTest {
            client.on(TdApi.GetLinkPreview::class, TdResult.Failure(TdError(404, "Not Found")))

            assertEquals(Outcome.Success(null), preview())
        }

    @Test
    fun `another error is passed on as a failure`() =
        runTest {
            client.on(TdApi.GetLinkPreview::class, TdResult.Failure(TdError(500, "Internal Server Error")))

            assertEquals(Outcome.Failure(DomainError.Unknown(500, "Internal Server Error")), preview())
        }

    @Test
    fun `a secret chat asks for no preview until the user allows them there`() =
        runTest {
            val secret = TdApiFixtures.chat(id = CHAT, type = TdApi.ChatTypeSecret(3, 42))
            client.on(TdApi.GetChat::class, TdResult.Success(secret))
            answerPreview()

            assertEquals(Outcome.Success(null), preview())
            assertEquals(emptyList<TdApi.GetLinkPreview>(), asked())

            settings.setSecretChatPreviews(true)
            preview()

            assertEquals(1, asked().size)
        }

    @Test
    fun `chosen options go along with their link cleaned`() =
        runTest {
            answerPreview()

            preview(options = LinkPreviewOptions(url = "https://example.com/b?utm_source=x", forceLargeMedia = true))

            val sent = asked().single().linkPreviewOptions
            assertEquals(
                listOf<Any?>("https://example.com/b", true, false),
                listOf(sent?.url, sent?.forceLargeMedia, sent?.isDisabled),
            )
        }

    @Test
    fun `without options none are sent`() =
        runTest {
            answerPreview()

            preview()

            assertNull(asked().single().linkPreviewOptions)
        }

    @Test
    fun `the first link skips links TDLib makes no preview of`() =
        runTest {
            val written = "tg://resolve?domain=a then example.com then $LINK"

            assertEquals(LINK, firstLink(text(written)))
        }

    @Test
    fun `a link behind text counts in the order of the text`() =
        runTest {
            val behind = "https://example.org/behind"

            assertEquals(behind, firstLink(behindText("here and $LINK", "here", behind)))
            assertEquals(LINK, firstLink(behindText("$LINK or here", "here", behind)))
        }

    @Test
    fun `a text without links has no first link`() =
        runTest {
            assertNull(firstLink(text("never mind")))
        }

    @Test
    fun `the first link comes back without tracking parameters while their removal is on`() =
        runTest {
            assertEquals(LINK, firstLink(text("see $TRACKED_LINK")))
        }

    private companion object {
        const val CHAT = 100L
        const val LINK = "https://example.com/a"
        const val TRACKED_LINK = "https://example.com/a?utm_source=x"

        /** Enough of TDLib's `url` entities for the addresses these tests write. */
        val WRITTEN_LINK = Regex("""tg://\S+|(https?://)?example\.(com|org)(/\S*)?""")
    }
}
