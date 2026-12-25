package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LinkPreviewOptionsTest {
    private val options =
        LinkPreviewOptions(url = "https://example.com/a", forceLargeMedia = true, showAboveText = true)

    @Test
    fun `an empty or blank text has no options`() {
        assertEquals(listOf(null, null), listOf("", "  \n ").map { LinkPreviewOptions(isDisabled = true).forText(it) })
        assertNull(options.forText(""))
    }

    @Test
    fun `a text that still has the link keeps the options as they are`() {
        assertEquals(options, options.forText("see https://example.com/a now"))
    }

    @Test
    fun `a text without the link leaves the choice of link to Telegram, and its size goes with it`() {
        val sized = options.copy(isDisabled = true, forceSmallMedia = true)

        assertEquals(
            LinkPreviewOptions(isDisabled = true, showAboveText = true),
            sized.forText("see https://example.com/b"),
        )
    }

    @Test
    fun `options that name no link are kept for any text`() {
        val disabled = LinkPreviewOptions(isDisabled = true, forceSmallMedia = true)

        assertEquals(disabled, disabled.forText("Hi"))
    }

    @Test
    fun `an edit that keeps the first link keeps the options as they are`() {
        val disabled = LinkPreviewOptions(isDisabled = true, forceSmallMedia = true)

        assertEquals(disabled, disabled.forEdit(listOf(LINK), listOf(LINK)))
    }

    @Test
    fun `a disabled preview ends when another link stands in front of its own`() {
        val disabled = LinkPreviewOptions(isDisabled = true)

        assertNull(disabled.forEdit(listOf(LINK), listOf(OTHER_LINK, LINK)))
    }

    @Test
    fun `options without a named link end when another link stands in front, keeping only above the text`() {
        val disabled = LinkPreviewOptions(isDisabled = true, showAboveText = true)

        assertEquals(
            LinkPreviewOptions(showAboveText = true),
            disabled.forEdit(listOf(LINK), listOf(OTHER_LINK, LINK)),
        )
    }

    @Test
    fun `a named link is kept wherever it stands in the text`() {
        val named = LinkPreviewOptions(url = LINK, forceLargeMedia = true)

        assertEquals(named, named.forEdit(listOf(LINK), listOf(OTHER_LINK, LINK)))
    }

    @Test
    fun `a disabled preview does not outlive a changed first link`() {
        val disabled = LinkPreviewOptions(isDisabled = true)

        assertNull(disabled.forEdit(listOf("https://exmaple.com/a", OTHER_LINK), listOf(LINK, OTHER_LINK)))
    }

    @Test
    fun `a disabled preview does not outlive the last link`() {
        assertNull(LinkPreviewOptions(isDisabled = true).forEdit(listOf(LINK), emptyList()))
    }

    @Test
    fun `the named link is found whatever its scheme, www, host case or slash at the end`() {
        val cases =
            listOf(
                LINK to "example.com/a",
                "HTTP://WWW.Example.COM/a/" to "example.com/a",
                "example.com/a" to "https://www.example.com/a/",
            )

        cases.forEach { (named, typed) ->
            val sized = options.copy(url = named)
            assertEquals(sized, sized.forEdit(emptyList(), listOf(typed)), "$named typed as $typed")
        }
    }

    @Test
    fun `a link named in a form that is not in the text stands for the first link`() {
        val sized = LinkPreviewOptions(url = "https://www.example.net/long", forceLargeMedia = true)

        assertEquals(sized, sized.forEdit(listOf(LINK), listOf(OTHER_LINK, LINK)))
        assertNull(sized.forEdit(listOf(LINK), listOf(OTHER_LINK)))
    }

    @Test
    fun `a path in another letter case is another link`() {
        val sized = options.copy(url = "example.com/A")

        assertEquals(
            LinkPreviewOptions(showAboveText = true),
            sized.forEdit(listOf("example.com/A"), listOf("example.com/a")),
        )
    }

    @Test
    fun `once the named link is gone only above the text is kept`() {
        val all = options.copy(isDisabled = true, forceSmallMedia = true)

        assertEquals(LinkPreviewOptions(showAboveText = true), all.forEdit(listOf(LINK), listOf(OTHER_LINK)))
    }

    @Test
    fun `once the named link is gone and nothing was above the text there are no options`() {
        val sized = options.copy(showAboveText = false)

        assertNull(sized.forEdit(listOf(LINK), listOf(OTHER_LINK)))
    }

    @Test
    fun `above the text is kept for a message that had no link`() {
        val above = LinkPreviewOptions(showAboveText = true)

        assertEquals(above, above.forEdit(emptyList(), listOf(LINK)))
    }

    @Test
    fun `the link is never part of the description`() {
        assertFalse("example.com" in options.toString())
    }

    private companion object {
        const val LINK = "https://example.com/a"
        const val OTHER_LINK = "https://example.org/b"
    }
}
