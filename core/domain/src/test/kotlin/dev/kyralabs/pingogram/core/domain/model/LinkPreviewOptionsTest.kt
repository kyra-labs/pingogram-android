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
    fun `a text without the link leaves the choice of link to Telegram and keeps the rest`() {
        assertEquals(options.copy(url = ""), options.forText("see https://example.com/b"))
    }

    @Test
    fun `options that name no link are kept for any text`() {
        val disabled = LinkPreviewOptions(isDisabled = true, forceSmallMedia = true)

        assertEquals(disabled, disabled.forText("Hi"))
    }

    @Test
    fun `the link is never part of the description`() {
        assertFalse("example.com" in options.toString())
    }
}
