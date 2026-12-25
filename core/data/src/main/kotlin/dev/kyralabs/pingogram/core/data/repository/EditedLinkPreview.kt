package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import org.drinkless.tdlib.TdApi

/**
 * The link preview options an edit of a text message sends ([LinkPreviewOptions.forEdit]): the message's own while
 * the link they are about is still in the new text ([TextLinks]).
 */
internal class EditedLinkPreview(
    private val client: TdlibClient,
) {
    private val links = TextLinks(client)

    suspend fun optionsFor(
        chatId: Long,
        messageId: Long,
        newText: FormattedText,
        options: LinkPreviewOptions,
    ): LinkPreviewOptions? {
        val old = (client.request(TdApi.GetMessage(chatId, messageId)) as? Outcome.Success)?.value?.content
        val oldLinks = (old as? TdApi.MessageText)?.text?.let { links.of(it, previewedOnly = true) }.orEmpty()
        return options.forEdit(oldLinks, links.of(newText, previewedOnly = false))
    }
}
