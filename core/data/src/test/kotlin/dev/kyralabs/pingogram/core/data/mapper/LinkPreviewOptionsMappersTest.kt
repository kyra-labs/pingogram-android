package dev.kyralabs.pingogram.core.data.mapper

import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The link preview options of a text message and of a text draft. */
class LinkPreviewOptionsMappersTest {
    private val disabled = TdApi.LinkPreviewOptions(true, "", false, false, false)
    private val above = TdApi.LinkPreviewOptions(false, "https://example.com/a", false, true, true)
    private val mappedAbove =
        LinkPreviewOptions(url = "https://example.com/a", forceLargeMedia = true, showAboveText = true)

    private fun messageOptions(options: TdApi.LinkPreviewOptions?): LinkPreviewOptions? {
        val content = TdApiFixtures.messageText("https://example.com/a").apply { linkPreviewOptions = options }
        return (TdApiFixtures.message(content = content).toMessage().content as MessageContent.Text).linkPreviewOptions
    }

    private fun draftOptions(options: TdApi.LinkPreviewOptions?): LinkPreviewOptions? {
        val content = TdApiFixtures.draftText("https://example.com/a").apply { linkPreviewOptions = options }
        val draft = chat(draftMessage = TdApiFixtures.draftMessage(content)).toChat(emptySet())?.draft
        return (draft?.content as DraftContent.Text).linkPreviewOptions
    }

    @Test
    fun `a text message keeps what its sender chose for the link preview`() {
        assertEquals(LinkPreviewOptions(isDisabled = true), messageOptions(disabled))
        assertEquals(mappedAbove, messageOptions(above))
    }

    @Test
    fun `a text message without options has none`() {
        assertNull(messageOptions(null))
    }

    @Test
    fun `a text draft keeps what was chosen for its link preview`() {
        assertEquals(LinkPreviewOptions(isDisabled = true), draftOptions(disabled))
        assertEquals(mappedAbove, draftOptions(above))
    }

    @Test
    fun `a text draft without options has none`() {
        assertNull(draftOptions(null))
    }
}
