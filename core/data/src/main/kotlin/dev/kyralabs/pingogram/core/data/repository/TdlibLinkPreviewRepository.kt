package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toLinkPreview
import dev.kyralabs.pingogram.core.data.mapper.toTdFormattedText
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.repository.LinkPreviewRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [LinkPreviewRepository] on TDLib's `getLinkPreview`, which sends what it is given to Telegram's servers: the
 * text's first link alone, as it will be sent ([OutgoingLinkCleaner]), never with its tracking parameters and never
 * with the words around it. Nothing is asked in a
 * secret chat while the user has not allowed previews there ([SecretChatLinkPreviews]). TDLib answers 404 for a
 * text without a preview. A link is never logged.
 */
@AccountScoped
class TdlibLinkPreviewRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        private val outgoingLinks: OutgoingLinkCleaner,
        private val linkPreviews: SecretChatLinkPreviews,
    ) : LinkPreviewRepository {
        private val links = TextLinks(client)

        override suspend fun firstLink(text: FormattedText): String? =
            links.of(outgoingLinks.clean(text), previewedOnly = true).firstOrNull()

        override suspend fun preview(
            chatId: Long,
            text: FormattedText,
            options: LinkPreviewOptions?,
        ): Outcome<LinkPreview?> {
            val sent = linkPreviews.optionsFor(chatId, options?.let { outgoingLinks.clean(it) })
            // TDLib sends Telegram the whole text it is given: only the link goes, never the words around it.
            val link =
                sent?.url?.takeIf { it.isNotEmpty() }
                    ?: links.of(outgoingLinks.clean(text), previewedOnly = true).firstOrNull()
            if (sent?.isDisabled == true || link == null) return Outcome.Success(null)
            val request = TdApi.GetLinkPreview(TdApi.FormattedText(link, emptyArray()), sent)
            return when (val answer = client.request(request)) {
                is Outcome.Success -> Outcome.Success(answer.value.toLinkPreview())
                is Outcome.Failure -> if (answer.error == DomainError.NotFound) Outcome.Success(null) else answer
            }
        }
    }
