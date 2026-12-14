package dev.kyralabs.pingogram.feature.settings.ui.network

/**
 * The proxy links in [text], each once, in the order they appear: `tg://proxy?…` and `tg://socks?…`, and
 * `t.me/proxy?…` and `t.me/socks?…` with or without `https://` (also on `telegram.me`). Only finds them; TDLib reads
 * each one ([ProxiesEvent.PasteProxies]). Punctuation that ends a sentence after a link is not part of it.
 */
internal fun proxyLinks(text: String): List<String> =
    PROXY_LINK
        .findAll(text)
        .map { match -> match.value.trimEnd { it in TRAILING_PUNCTUATION } }
        .distinct()
        .toList()

private val PROXY_LINK =
    Regex(
        """(?:tg://(?:proxy|socks)|(?:https?://)?(?:www\.)?(?:t|telegram)\.me/(?:proxy|socks))\?[^\s<>"']+""",
        RegexOption.IGNORE_CASE,
    )

private const val TRAILING_PUNCTUATION = ".,;:!?)]}"
