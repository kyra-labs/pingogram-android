package dev.kyralabs.pingogram.feature.chats.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which of the Chats header's buttons show ([HeaderButton.shown]) and how many fit beside the overflow button. */
class HeaderButtonTest {
    @Test
    fun `Mentions and replies always shows, the others while they have something, in the bar's order`() {
        assertEquals(listOf(HeaderButton.Mentions), shown())
        assertEquals(
            HeaderButton.entries.toList(),
            shown(hiddenArchive = true, drafts = true, unanswered = true, downloads = true, proxy = true),
        )
        assertEquals(listOf(HeaderButton.Mentions, HeaderButton.Proxy), shown(proxy = true))
    }

    @Test
    fun `every button stays in the row while all of them fit, with no overflow button`() {
        assertEquals(3, HeaderButton.inRow(listOf(48, 56, 56), overflowWidth = 56, maxWidth = 160))
    }

    @Test
    fun `the last button also takes the overflow button's room, as no menu is needed then`() {
        // 48 + 56 leaves 32 beside the overflow button: too little for the last, but it may have the 56 of the button.
        assertEquals(3, HeaderButton.inRow(listOf(48, 56, 56), overflowWidth = 56, maxWidth = 192))
    }

    @Test
    fun `the buttons that do not fit beside the overflow button go into its menu, from the first that does not`() {
        assertEquals(1, HeaderButton.inRow(listOf(48, 56, 56, 56), overflowWidth = 56, maxWidth = 146))
        assertEquals(2, HeaderButton.inRow(listOf(48, 56, 56, 56), overflowWidth = 56, maxWidth = 197))
    }

    @Test
    fun `with no room beside the overflow button every button goes into its menu`() {
        assertEquals(0, HeaderButton.inRow(listOf(48, 56), overflowWidth = 56, maxWidth = 60))
    }

    private fun shown(
        hiddenArchive: Boolean = false,
        drafts: Boolean = false,
        unanswered: Boolean = false,
        downloads: Boolean = false,
        proxy: Boolean = false,
    ) = HeaderButton.shown(hiddenArchive, drafts, unanswered, downloads, proxy)
}
