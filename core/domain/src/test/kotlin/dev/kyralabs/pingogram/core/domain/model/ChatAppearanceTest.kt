package dev.kyralabs.pingogram.core.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Message text's size steps (`docs/DESIGN_SYSTEM.md` §3.2): 75% to 130% in 5% steps. */
class ChatAppearanceTest {
    @Test
    fun `text size goes down to 75 percent and no further`() {
        assertEquals(0.75f, ChatAppearance.MIN_TEXT_SCALE)
        assertEquals(0.75f, ChatAppearance.textScaleOf(0.75f))
        assertEquals(0.75f, ChatAppearance.textScaleOf(0.5f))
        assertEquals(0.8f, ChatAppearance.textScaleOf(0.79f))
    }

    @Test
    fun `text size steps by 5 percent up to 130 percent`() {
        assertEquals(0.85f, ChatAppearance.textScaleOf(0.86f))
        assertEquals(1.3f, ChatAppearance.textScaleOf(1.3f))
        assertEquals(1.3f, ChatAppearance.textScaleOf(2f))
    }
}
