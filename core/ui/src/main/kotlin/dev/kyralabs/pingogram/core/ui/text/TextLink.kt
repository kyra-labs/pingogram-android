package dev.kyralabs.pingogram.core.ui.text

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.TextEntityType

/** A link of a text: the [text] it shows, and the [url] it opens. */
data class TextLink(
    val text: String,
    val url: String,
) {
    override fun toString() = "TextLink(…)"
}

/**
 * The links [toAnnotatedString] makes of this text, in its order, for where they cannot be tapped themselves (a screen
 * reader's actions): none inside a hidden spoiler, unless [spoilersRevealed].
 */
fun FormattedText.links(spoilersRevealed: Boolean = false): List<TextLink> {
    val ranges = entities.mapNotNull { it.rangeIn(text) }
    val hidden = if (spoilersRevealed) emptyList() else ranges.filter { it.type == TextEntityType.Spoiler }
    return ranges.sortedBy { it.start }.mapNotNull { range ->
        val part = text.substring(range.start, range.end)
        range.type
            .url(part)
            ?.takeIf { hidden.none { spoiler -> spoiler.overlaps(range) } }
            ?.let { TextLink(part, it) }
    }
}
