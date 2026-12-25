package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions

/**
 * The preview of a link while its text is written (`REQUIREMENTS.md` FR-C5). Telegram's servers make it, so asking
 * for one sends them the link: the composer asks only when the text's first link changed and typing paused.
 */
interface LinkPreviewRepository {
    /**
     * The link of [text] Telegram would make a preview of, as it will be sent (without tracking parameters while
     * "Remove tracking from links" is on); null for a text without one. Asks nothing of the network.
     */
    suspend fun firstLink(text: FormattedText): String?

    /**
     * The preview Telegram makes of [text], as it will be sent to chat [chatId] with [options]; null for a text
     * without one, and in a secret chat while the user has not allowed previews there, where nothing is asked. Fails
     * as any request does (offline, flood wait).
     */
    suspend fun preview(
        chatId: Long,
        text: FormattedText,
        options: LinkPreviewOptions? = null,
    ): Outcome<LinkPreview?>
}
