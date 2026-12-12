package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** How a group's bubbles take their senders' hues. */
class GroupBubblesTest {
    @Test
    fun `new users get the default, which colors no bubble`() {
        assertEquals(GroupBubbles.Default, ChatAppearance().groupBubbles)
        assertFalse(GroupBubbles.Default.hasHues)
        assertFalse(GroupBubbles.Default.isVibrant)
    }

    @Test
    fun `tinted and vibrant take the hues, only vibrant fills the bubble with them`() {
        assertTrue(GroupBubbles.Tinted.hasHues)
        assertFalse(GroupBubbles.Tinted.isVibrant)
        assertTrue(GroupBubbles.Vibrant.hasHues)
        assertTrue(GroupBubbles.Vibrant.isVibrant)
    }
}
