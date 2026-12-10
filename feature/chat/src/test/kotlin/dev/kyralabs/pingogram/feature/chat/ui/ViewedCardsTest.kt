package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * [viewedCards] counts a sponsored card wholly within the viewport, or filling it, and no other entry; a frame that
 * shows no such card returns the one empty set, so a scroll past the cards makes nothing.
 */
class ViewedCardsTest {
    private val cards = mapOf<Any, Long>(AD to AD_ID, TALL to TALL_ID)

    @Test
    fun `a frame showing no card wholly returns the one empty set`() {
        val partly = listOf(Entry(MESSAGE, offset = 0, size = ROW), Entry(AD, offset = VIEWPORT - ROW / 2, size = ROW))

        assertSame(emptySet<Long>(), partly.viewedCards(cards, VIEWPORT))
        assertSame(emptySet<Long>(), emptyList<LazyListItemInfo>().viewedCards(cards, VIEWPORT))
    }

    @Test
    fun `a card wholly in view counts, one cut by an edge does not`() {
        val entries =
            listOf(
                Entry(AD, offset = 0, size = ROW),
                Entry(MESSAGE, offset = ROW, size = ROW),
                Entry(TALL, offset = -1, size = ROW),
            )

        assertEquals(setOf(AD_ID), entries.viewedCards(cards, VIEWPORT))
    }

    @Test
    fun `a card taller than the viewport counts once it fills it`() {
        val fills = listOf(Entry(TALL, offset = -ROW, size = VIEWPORT + 2 * ROW))
        val short = listOf(Entry(TALL, offset = ROW, size = VIEWPORT + 2 * ROW))

        assertEquals(setOf(TALL_ID), fills.viewedCards(cards, VIEWPORT))
        assertSame(emptySet<Long>(), short.viewedCards(cards, VIEWPORT))
    }

    private data class Entry(
        override val key: Any,
        override val offset: Int,
        override val size: Int,
    ) : LazyListItemInfo {
        override val index: Int = 0
    }

    private companion object {
        const val VIEWPORT = 1_000
        const val ROW = 100
        const val AD = "ad"
        const val TALL = "tall"
        const val MESSAGE = "message"
        const val AD_ID = 7L
        const val TALL_ID = 8L
    }
}
