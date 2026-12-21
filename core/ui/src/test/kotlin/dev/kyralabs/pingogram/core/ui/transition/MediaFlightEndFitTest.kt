package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Rect
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** [fittedIn]: where a flight heads until the viewer's page is laid out. */
class MediaFlightEndFitTest {
    private val bounds = Rect(0f, 100f, 400f, 900f)

    private fun Rect.assertRect(expected: Rect) {
        assertEquals(expected.left, left, EPSILON, "left of $this")
        assertEquals(expected.top, top, EPSILON, "top of $this")
        assertEquals(expected.right, right, EPSILON, "right of $this")
        assertEquals(expected.bottom, bottom, EPSILON, "bottom of $this")
    }

    @Test
    fun `a wide picture fits the width and is centred in the height`() {
        val fitted = checkNotNull(MediaFlightEnd(Rect(10f, 10f, 210f, 110f)).fittedIn(bounds))

        // 200 x 100 scaled by 2 is 400 x 200, centred on (200, 500).
        fitted.picture.assertRect(Rect(0f, 400f, 400f, 600f))
    }

    @Test
    fun `a tall picture fits the height and is centred in the width`() {
        val fitted = checkNotNull(MediaFlightEnd(Rect(0f, 0f, 100f, 400f)).fittedIn(bounds))

        // 100 x 400 scaled by 2 is 200 x 800, centred on (200, 500).
        fitted.picture.assertRect(Rect(100f, 100f, 300f, 900f))
    }

    @Test
    fun `the fitted picture keeps its aspect ratio`() {
        val picture = Rect(5f, 7f, 305f, 107f)

        val fitted = checkNotNull(MediaFlightEnd(picture).fittedIn(bounds)).picture

        assertEquals(picture.width / picture.height, fitted.width / fitted.height, EPSILON)
    }

    @Test
    fun `the fitted end shows all of its picture with square corners`() {
        val end =
            MediaFlightEnd(
                picture = Rect(0f, 0f, 200f, 100f),
                visible = Rect(50f, 0f, 150f, 100f),
                corners = MediaFlightCorners(8f, 8f, 8f, 8f),
            )

        val fitted = checkNotNull(end.fittedIn(bounds))

        assertEquals(fitted.picture, fitted.visible)
        assertEquals(MediaFlightCorners.Square, fitted.corners)
    }

    @Test
    fun `an empty picture has nothing to fit`() {
        assertNull(MediaFlightEnd(Rect(10f, 10f, 10f, 50f)).fittedIn(bounds))
    }

    @Test
    fun `empty bounds have nothing to fit in`() {
        assertNull(MediaFlightEnd(Rect(0f, 0f, 100f, 100f)).fittedIn(Rect(0f, 0f, 0f, 0f)))
        assertNotNull(MediaFlightEnd(Rect(0f, 0f, 100f, 100f)).fittedIn(bounds))
    }

    private companion object {
        const val EPSILON = 0.01f
    }
}
