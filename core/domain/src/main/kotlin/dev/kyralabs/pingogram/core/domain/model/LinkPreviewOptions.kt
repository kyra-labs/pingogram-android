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
     * These options for the draft [text]: none for an empty text. When [url] is no longer in the text, Telegram
     * chooses the link again, and the picture's size goes with the link it was chosen for.
     */
    fun forText(text: String): LinkPreviewOptions? =
        when {
            text.isBlank() -> null
            url.isNotEmpty() && url !in text -> copy(url = "", forceSmallMedia = false, forceLargeMedia = false)
            else -> this
        }

    /**
     * These options of a sent message for its edited text, given the links Telegram would make the message's
     * preview of ([oldLinks]) and all links of the new text ([newLinks]). They are kept as they are while the link
     * they are about is still there: the named [url] anywhere in the text (the message's first link stands for a
     * [url] Telegram reports in another form than the one written), and without a named one the message's first
     * link, while it is still the first: the preview belongs to the first link, so a new one in front gets its own.
     * Once it is gone only [showAboveText] is kept: a link without a preview is reported as [isDisabled] too, and a
     * size belongs to the link it was chosen for.
     */
    fun forEdit(
        oldLinks: List<String>,
        newLinks: List<String>,
    ): LinkPreviewOptions? {
        val there = if (url.isEmpty()) newLinks.take(1) else newLinks
        val about = listOfNotNull(url.takeIf { it.isNotEmpty() }, oldLinks.firstOrNull()).map(::linkKey)
        return when {
            there.any { linkKey(it) in about } -> this
            showAboveText -> LinkPreviewOptions(showAboveText = true)
            else -> null
        }
    }

    // A link is never logged.
    override fun toString() = "LinkPreviewOptions(…)"

    private companion object {
        val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
        const val WWW = "www."

        /** [link] as it is compared: without scheme, "www." and a slash at the end, the host in lower case. */
        fun linkKey(link: String): String {
            val bare = link.trim().replace(SCHEME, "")
            val hostEnd = bare.indexOfAny(charArrayOf('/', '?', '#')).takeIf { it >= 0 } ?: bare.length
            val host = bare.substring(0, hostEnd).lowercase().removePrefix(WWW)
            return (host + bare.substring(hostEnd)).removeSuffix("/")
        }
    }
}
