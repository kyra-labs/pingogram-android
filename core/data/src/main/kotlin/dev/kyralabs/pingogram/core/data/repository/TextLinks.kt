package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.mapper.toTdFormattedText
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import org.drinkless.tdlib.TdApi

/**
 * The links of a text, in its order: a sent message's are its `url` and `text_url` entities; those of a text being
 * written are found by TDLib (`getTextEntities`, offline), as it will find them when the text is sent.
 */
internal class TextLinks(
    private val client: TdlibClient,
) {
    /** The links of [text], a text being written; with [previewedOnly], those TDLib makes a preview of. */
    suspend fun of(
        text: FormattedText,
        previewedOnly: Boolean,
    ): List<String> {
        val found = (client.request(TdApi.GetTextEntities(text.text)) as? Outcome.Success)?.value?.entities.orEmpty()
        val own = text.toTdFormattedText().entities.orEmpty()
        val all = TdApi.FormattedText(text.text, (found.asList() + own).sortedBy { it.offset }.toTypedArray())
        return of(all, previewedOnly)
    }

    /** The links of [text]; with [previewedOnly], those TDLib makes a preview of (its `get_first_url`). */
    fun of(
        text: TdApi.FormattedText,
        previewedOnly: Boolean,
    ): List<String> =
        text.entities.orEmpty().mapNotNull { entity ->
            when (val type = entity.type) {
                is TdApi.TextEntityTypeUrl -> {
                    val end = (entity.offset + entity.length).coerceAtMost(text.text.length)
                    val link = text.text.substring(entity.offset.coerceIn(0, end), end)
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
