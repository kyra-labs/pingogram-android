package dev.kyralabs.pingogram.core.domain.model

/**
 * What the writer of a text chose for its link preview (td_api.tl `linkPreviewOptions`): none at all
 * ([isDisabled]), the link to show instead of the text's first one ([url], empty for the first one), its picture
 * small or large, and the preview above the text. A text sent, edited or saved as a draft takes them along, so a
 * choice made once, on any device, is kept.
 */
data class LinkPreviewOptions(
    val isDisabled: Boolean = false,
    val url: String = "",
    val forceSmallMedia: Boolean = false,
    val forceLargeMedia: Boolean = false,
    val showAboveText: Boolean = false,
) {
    /**
     * These options for [text]: none for an empty text, and Telegram's choice of link when [url] is no longer in
     * the text.
     */
    fun forText(text: String): LinkPreviewOptions? =
        when {
            text.isBlank() -> null
            url.isNotEmpty() && url !in text -> copy(url = "")
            else -> this
        }

    // A link is never logged.
    override fun toString() = "LinkPreviewOptions(…)"
}
