package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.mapper.toTdFormattedText
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import org.drinkless.tdlib.TdApi

/**
 * The link preview options an edit of a text message sends ([LinkPreviewOptions.forEdit]): the message's own while
 * the link they are about is still in the new text. The message's links are its `url` and `text_url` entities;
 * those of the new text are found by TDLib (`getTextEntities`, offline), as it will find them when the edit is sent.
 */
internal class EditedLinkPreview(
    private val client: TdlibClient,
) {
    suspend fun optionsFor(
        chatId: Long,
        messageId: Long,
        newText: FormattedText,
        options: LinkPreviewOptions,
    ): LinkPreviewOptions? {
        val old = (client.request(TdApi.GetMessage(chatId, messageId)) as? Outcome.Success)?.value?.content
        val oldLinks = (old as? TdApi.MessageText)?.text?.links(previewedOnly = true).orEmpty()
        return options.forEdit(oldLinks, newText.links())
    }

    private suspend fun FormattedText.links(): List<String> {
        val found = (client.request(TdApi.GetTextEntities(text)) as? Outcome.Success)?.value?.entities.orEmpty()
        val own = toTdFormattedText().entities.orEmpty()
        val all = TdApi.FormattedText(text, (found.asList() + own).sortedBy { it.offset }.toTypedArray())
        return all.links(previewedOnly = false)
    }

    /** The text's links in its order; with [previewedOnly], those TDLib makes a preview of (its `get_first_url`). */
    private fun TdApi.FormattedText.links(previewedOnly: Boolean): List<String> =
        entities.orEmpty().mapNotNull { entity ->
            when (val type = entity.type) {
                is TdApi.TextEntityTypeUrl -> {
                    val end = (entity.offset + entity.length).coerceAtMost(text.length)
                    val link = text.substring(entity.offset.coerceIn(0, end), end)
                    link.takeUnless { previewedOnly && (it.hasOtherScheme() || it.none { c -> c in PATH_START }) }
                }

                is TdApi.TextEntityTypeTextUrl -> {
                    type.url.takeUnless { previewedOnly && it.hasOtherScheme() }
                }

                else -> {
                    null
                }
            }
        }

    private fun String.hasOtherScheme() = OTHER_SCHEMES.any { startsWith(it, ignoreCase = true) }

    private companion object {
        /** Links of these kinds never get a preview. */
        val OTHER_SCHEMES = listOf("tg:", "ton:", "tonsite:", "ftp:")

        /** A written link without any of these is a bare domain, which gets no preview by itself. */
        const val PATH_START = "/?#"
    }
}
