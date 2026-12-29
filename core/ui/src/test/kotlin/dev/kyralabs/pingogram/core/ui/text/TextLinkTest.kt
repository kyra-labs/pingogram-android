package dev.kyralabs.pingogram.core.ui.text

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [links]: the links of a text as [toAnnotatedString] makes them, for where they cannot be tapped themselves. */
class TextLinkTest {
    @Test
    fun `every kind of link is there in the text's order, with what it opens`() {
        val text =
            FormattedText(
                "site a@b.org example.org bold",
                persistentListOf(
                    TextEntity(13, 11, TextEntityType.Url),
                    TextEntity(5, 7, TextEntityType.EmailAddress),
                    TextEntity(0, 4, TextEntityType.TextUrl("https://example.org/site")),
                    TextEntity(25, 4, TextEntityType.Bold),
                ),
            )

        assertEquals(
            listOf(
                TextLink("site", "https://example.org/site"),
                TextLink("a@b.org", "mailto:a@b.org"),
                TextLink("example.org", "https://example.org"),
            ),
            text.links(),
        )
    }

    @Test
    fun `a link in a spoiler is there once it is revealed`() {
        val text =
            FormattedText(
                "see example.org",
                persistentListOf(TextEntity(0, 15, TextEntityType.Spoiler), TextEntity(4, 11, TextEntityType.Url)),
            )

        assertEquals(emptyList<TextLink>(), text.links())
        assertEquals(listOf(TextLink("example.org", "https://example.org")), text.links(spoilersRevealed = true))
    }

    @Test
    fun `an entity past the text's end is cut to it`() {
        val text = FormattedText("example.org", persistentListOf(TextEntity(0, 99, TextEntityType.Url)))

        assertEquals(listOf(TextLink("example.org", "https://example.org")), text.links())
    }
}
