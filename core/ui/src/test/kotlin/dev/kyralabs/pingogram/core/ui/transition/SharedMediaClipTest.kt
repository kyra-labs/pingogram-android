package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * A shared media's clip cut to the conversation's viewport ([cutTo]) stays one rounded rectangle, so the renderer
 * clips to it without a mask (`docs/audit/m3-expressive-full-audit-2026-12.md` MV-03).
 */
class SharedMediaClipTest {
    private val media =
        RoundRect(
            rect = Rect(0f, 100f, 400f, 500f),
            topLeft = CornerRadius(1f),
            topRight = CornerRadius(2f),
            bottomRight = CornerRadius(3f),
            bottomLeft = CornerRadius(4f),
        )

    @Test
    fun `without a cut, or one that holds the media, the rounded rectangle is kept as it is`() {
        assertSame(media, media.cutTo(null))
        assertSame(media, media.cutTo(Rect(0f, 0f, 400f, 800f)))
        assertSame(media, media.cutTo(Rect(0f, 100f, 400f, 500f)))
    }

    @Test
    fun `a cut across the top keeps the rest, square where it cuts and round below`() {
        val cut = media.cutTo(Rect(0f, 150f, 400f, 800f))

        assertEquals(
            RoundRect(
                rect = Rect(0f, 150f, 400f, 500f),
                topLeft = CornerRadius.Zero,
                topRight = CornerRadius.Zero,
                bottomRight = CornerRadius(3f),
                bottomLeft = CornerRadius(4f),
            ),
            cut,
        )
    }

    @Test
    fun `a cut on the end and the bottom squares the corners on those edges only`() {
        val cut = media.cutTo(Rect(0f, 0f, 300f, 450f))

        assertEquals(
            RoundRect(
                rect = Rect(0f, 100f, 300f, 450f),
                topLeft = CornerRadius(1f),
                topRight = CornerRadius.Zero,
                bottomRight = CornerRadius.Zero,
                bottomLeft = CornerRadius.Zero,
            ),
            cut,
        )
    }

    @Test
    fun `media wholly outside the viewport shows nothing`() {
        assertNull(media.cutTo(Rect(0f, 600f, 400f, 800f)))
    }
}
