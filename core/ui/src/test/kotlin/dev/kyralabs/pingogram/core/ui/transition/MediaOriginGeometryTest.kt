package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** The pure parts of a bubble's media origin: the crop it draws its picture with, its corners, and the registry. */
class MediaOriginGeometryTest {
    private val box = Rect(0f, 0f, 100f, 100f)

    @Test
    fun `a wide picture in a square box overflows left and right equally and matches top and bottom`() {
        val picture = cropFill(box, 200, 100)

        assertEquals(Rect(-50f, 0f, 150f, 100f), picture)
    }

    @Test
    fun `a tall picture in a square box overflows top and bottom equally and matches left and right`() {
        val picture = cropFill(box, 100, 400)

        assertEquals(Rect(0f, -150f, 100f, 250f), picture)
    }

    @Test
    fun `a picture of the box's aspect ratio fills exactly the box`() {
        assertEquals(box, cropFill(box, 50, 50))
        assertEquals(Rect(0f, 0f, 200f, 100f), cropFill(Rect(0f, 0f, 200f, 100f), 400, 200))
    }

    @Test
    fun `a picture without a width or a height is the box itself`() {
        assertSame(box, cropFill(box, 0, 100))
        assertSame(box, cropFill(box, 100, 0))
        assertSame(box, cropFill(box, -4, 100))
        assertSame(box, cropFill(box, 100, -4))
    }

    @Test
    fun `a box away from the origin keeps its centre`() {
        val away = Rect(300f, 500f, 400f, 600f)

        val picture = cropFill(away, 200, 100)

        assertEquals(away.center, picture.center)
        assertEquals(Rect(250f, 500f, 450f, 600f), picture)
    }

    @Test
    fun `corners of four sizes become pixels at the density in the start and end order of left to right`() {
        val corners = FOUR_CORNERS.flightCorners(SIZE, DENSITY, LayoutDirection.Ltr)

        assertEquals(MediaFlightCorners(topLeft = 10f, topRight = 20f, bottomRight = 30f, bottomLeft = 40f), corners)
    }

    @Test
    fun `corners mirror in a right to left layout`() {
        val corners = FOUR_CORNERS.flightCorners(SIZE, DENSITY, LayoutDirection.Rtl)

        assertEquals(MediaFlightCorners(topLeft = 20f, topRight = 10f, bottomRight = 40f, bottomLeft = 30f), corners)
    }

    @Test
    fun `a percent corner resolves against the size`() {
        val shape: CornerBasedShape = RoundedCornerShape(percent = 25)

        val corners = shape.flightCorners(Size(200f, 100f), DENSITY, LayoutDirection.Ltr)

        assertEquals(MediaFlightCorners(25f, 25f, 25f, 25f), corners)
    }

    @Test
    fun `a published origin is found by its message`() {
        val origins = MediaOrigins()
        val node = node(1L)

        origins.publish(node)

        assertSame(node, origins[key(1L)])
        assertNull(origins[key(2L)])
    }

    @Test
    fun `a withdrawn origin is gone`() {
        val origins = MediaOrigins()
        val node = node(1L)
        origins.publish(node)

        origins.withdraw(node)

        assertNull(origins[key(1L)])
    }

    @Test
    fun `a second origin for a message replaces the first and the first's withdrawal leaves the second`() {
        val origins = MediaOrigins()
        val first = node(1L)
        val second = node(1L)
        origins.publish(first)
        origins.publish(second)
        assertSame(second, origins[key(1L)])

        origins.withdraw(first)

        assertSame(second, origins[key(1L)])
    }

    @Test
    fun `withdrawing an origin that was never published changes nothing`() {
        val origins = MediaOrigins()
        val published = node(1L)
        origins.publish(published)

        origins.withdraw(node(1L))
        origins.withdraw(node(2L))

        assertSame(published, origins[key(1L)])
        assertNull(origins[key(2L)])
    }

    private fun node(messageId: Long) = MediaOriginNode(messageId, RoundedCornerShape(4.dp))

    private fun key(messageId: Long) = MediaFlightKey(0L, messageId)

    private companion object {
        val DENSITY = Density(2.5f)
        val SIZE = Size(400f, 300f)
        val FOUR_CORNERS = RoundedCornerShape(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 12.dp, bottomStart = 16.dp)
    }
}
