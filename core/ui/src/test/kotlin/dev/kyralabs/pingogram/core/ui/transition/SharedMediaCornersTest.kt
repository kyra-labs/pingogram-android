package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSimple
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.component.MAX_CORNER_PARTS
import dev.kyralabs.pingogram.core.ui.theme.PingogramShapes
import dev.kyralabs.pingogram.core.ui.theme.messageBubble
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A shared media's way between its bubble and the viewer takes no mask: the overlay clips to a rectangle
 * ([ViewportClip]), and the viewer's media rounds its corners in layers of one radius each ([morphingCorners]), which
 * together cover what the one rounded rectangle of differing corners, cut to the viewport, covered before.
 */
class SharedMediaCornersTest {
    @Test
    fun `the overlay clips to the bounds, or to the part of them within the viewport`() {
        val bounds = Rect(0f, 100f, 400f, 500f)

        assertEquals(bounds, overlayClipRect(null, bounds))
        assertEquals(bounds, overlayClipRect(Rect(0f, 0f, 400f, 800f), bounds))
        assertEquals(Rect(0f, 150f, 400f, 500f), overlayClipRect(Rect(0f, 150f, 400f, 800f), bounds))
        assertEquals(Rect(0f, 100f, 300f, 450f), overlayClipRect(Rect(0f, 0f, 300f, 450f), bounds))
        assertNull(overlayClipRect(Rect(0f, 600f, 400f, 800f), bounds))
    }

    @Test
    fun `every layer clips to a round rect of one radius, or to a rectangle`() {
        forEachCase(CUTS.take(1)) { case ->
            for ((part, outline) in case.layers.withIndex()) {
                val simple = outline !is Outline.Rounded || outline.roundRect.isSimple
                assertTrue(outline !is Outline.Generic && simple, "$case, layer $part: $outline")
            }
        }
    }

    @Test
    fun `the overlay and the layers cover what the rounded rectangle cut to the viewport did`() {
        forEachCase(CUTS) { case ->
            val before = case.morphed().cutTo(case.cut)
            case.forEachSample { point ->
                assertEquals(before?.contains(point) == true, case.covers(point)) { "$case at $point" }
            }
        }
    }

    @Test
    fun `a viewport edge within a corner's radius shows the part of the round corner below it`() {
        // Before, the corners along an edge the viewport cut were square however little it cut; now the media keeps
        // its corner there, cut by the viewport, as the conversation shows the bubble under its bars.
        forEachCase(listOf(ShallowCut)) { case ->
            val morphed = case.morphed()
            val cut = case.cut!!
            case.forEachSample { point ->
                assertEquals(morphed.contains(point) && cut.contains(point), case.covers(point)) { "$case at $point" }
            }
        }
        val case = Case(PingogramShapes.extraLarge, fraction = 0f, LayoutDirection.Ltr, ShallowCut)
        val nearCorner = Offset(BOUNDS.left + 1.5f, BOUNDS.top + SHALLOW + 1.5f)
        assertTrue(case.morphed().cutTo(case.cut)!!.contains(nearCorner))
        assertFalse(case.covers(nearCorner))
    }

    /** A viewer's media of [from]'s corners in the bubble, at [fraction] of its way to the viewer, cut by [cutOf]. */
    private class Case(
        val from: CornerBasedShape,
        val fraction: Float,
        val direction: LayoutDirection,
        cutOf: (Rect) -> Rect?,
    ) {
        val bounds = BOUNDS
        val size = bounds.size
        val cut = cutOf(bounds)
        private val clip = overlayClipRect(cut, bounds)

        /** What the layers that clip clip to, on the bounds' own coordinates. */
        val layers =
            (0 until MAX_CORNER_PARTS).mapNotNull { part ->
                CornerMorph(from, FullBleedShape)
                    .layer(fraction, part, size, DENSITY)
                    ?.createOutline(size, direction, DENSITY)
            }

        /** Whether the overlay's rectangle and every layer, placed on the bounds, cover [point]. */
        fun covers(point: Offset): Boolean {
            val local = point - bounds.topLeft
            return clip != null && clip.contains(point) && layers.all { it.covers(local) }
        }

        /** The one rounded rectangle the overlay clipped the viewer's media to before, uncut. */
        fun morphed(): RoundRect {
            val t = fraction.coerceIn(0f, 1f)

            fun radius(start: CornerSize) =
                CornerRadius(lerp(start.toPx(size, DENSITY), ZeroCornerSize.toPx(size, DENSITY), t).coerceAtLeast(0f))

            val ltr = direction == LayoutDirection.Ltr
            return RoundRect(
                rect = bounds,
                topLeft = radius(if (ltr) from.topStart else from.topEnd),
                topRight = radius(if (ltr) from.topEnd else from.topStart),
                bottomRight = radius(if (ltr) from.bottomEnd else from.bottomStart),
                bottomLeft = radius(if (ltr) from.bottomStart else from.bottomEnd),
            )
        }

        /**
         * [check]s a point in every pixel from just outside each corner of the bounds, and of their part within the
         * cut, to past the largest corner's radius; one every few pixels elsewhere.
         */
        inline fun forEachSample(check: (Offset) -> Unit) {
            val reach = CORNER_REACH + MARGIN
            for (rect in listOfNotNull(bounds, clip).distinct()) {
                for ((x, y, inward) in rect.corners()) {
                    for (index in 0 until reach * reach) {
                        val dx = index / reach - MARGIN + HALF
                        val dy = index % reach - MARGIN + HALF
                        check(Offset(x + inward.x * dx, y + inward.y * dy))
                    }
                }
            }
            val columns = (size.width / GRID).toInt() + 1
            val rows = (size.height / GRID).toInt() + 1
            for (index in 0 until columns * rows) {
                check(Offset(bounds.left + index / rows * GRID + HALF, bounds.top + index % rows * GRID + HALF))
            }
        }

        /** Each corner of this rectangle, with the way into it from there. */
        fun Rect.corners() =
            listOf(
                Triple(left, top, Offset(1f, 1f)),
                Triple(right, top, Offset(-1f, 1f)),
                Triple(right, bottom, Offset(-1f, -1f)),
                Triple(left, bottom, Offset(1f, -1f)),
            )

        override fun toString() = "$from at $fraction, $direction, cut to $cut"
    }

    private fun forEachCase(
        cuts: List<(Rect) -> Rect?>,
        check: (Case) -> Unit,
    ) {
        for ((from, fraction, direction) in SETTINGS) {
            for (cut in cuts) check(Case(from, fraction, direction, cut))
        }
    }

    private companion object {
        val DENSITY = Density(2.75f)
        val BOUNDS = Rect(37f, 120f, 677f, 600f)

        /** Past `extraLarge`'s 28 dp at this density, in pixels. */
        const val CORNER_REACH = 84
        const val MARGIN = 4
        const val GRID = 16f
        const val HALF = 0.5f
        const val SHALLOW = 20f

        /** The eight bubble shapes, each alone, under a header, above a caption, and both: the corners media shows. */
        val MEDIA_SHAPES =
            listOf(true, false).flatMap { outgoing ->
                listOf(true, false).flatMap { joinsPrevious ->
                    listOf(true, false).flatMap { joinsNext ->
                        val bubble = PingogramShapes.messageBubble(outgoing, joinsPrevious, joinsNext)
                        listOf(true, false).flatMap { header ->
                            listOf(true, false).map { caption -> bubble.mediaCorners(header, caption) }
                        }
                    }
                }
            }

        /** At the bubble, on the way (with a spring's overshoot both ways), nearly square and at the viewer. */
        val FRACTIONS = listOf(-0.2f, 0f, 0.1f, 0.5f, 0.9f, 0.995f, 1f, 1.2f)

        /** Each media shape at each fraction in each layout direction. */
        val SETTINGS =
            MEDIA_SHAPES.flatMap { from ->
                FRACTIONS.flatMap { fraction -> LayoutDirection.entries.map { Triple(from, fraction, it) } }
            }

        /** No viewport; one holding the bounds; one cutting deep at the top, at the right and bottom; one past them. */
        val CUTS: List<(Rect) -> Rect?> =
            listOf(
                { null },
                { it.inflate(10f) },
                { Rect(it.left - 50f, it.top + 200f, it.right + 50f, it.bottom + 50f) },
                { Rect(it.left - 50f, it.top - 50f, it.right - 150f, it.bottom - 120f) },
                { Rect(it.left, it.bottom + 10f, it.right, it.bottom + 300f) },
            )

        /** A viewport whose top edge crosses the media within its corners' radius. */
        val ShallowCut: (Rect) -> Rect? = { Rect(it.left - 50f, it.top + SHALLOW, it.right + 50f, it.bottom + 50f) }

        /** The corners media shows in a bubble: square at the top under a header, at the bottom above a caption. */
        fun CornerBasedShape.mediaCorners(
            header: Boolean,
            caption: Boolean,
        ) = copy(
            topStart = if (header) ZeroCornerSize else topStart,
            topEnd = if (header) ZeroCornerSize else topEnd,
            bottomEnd = if (caption) ZeroCornerSize else bottomEnd,
            bottomStart = if (caption) ZeroCornerSize else bottomStart,
        )
    }
}

/** Whether this outline covers [point]. */
internal fun Outline.covers(point: Offset): Boolean =
    when (this) {
        is Outline.Rectangle -> rect.contains(point)
        is Outline.Rounded -> roundRect.contains(point)
        is Outline.Generic -> error("A path, which the renderer clips to through a mask: $this")
    }

/**
 * This rounded rectangle cut to [cut] as the overlay cut the media before: itself where [cut] is null or holds it, none
 * where they do not meet; otherwise their intersection, square at the corners of the edges [cut] trims.
 */
private fun RoundRect.cutTo(cut: Rect?): RoundRect? {
    val bounds = Rect(left, top, right, bottom)
    return when {
        cut == null || cut.intersect(bounds) == bounds -> this
        !cut.overlaps(bounds) -> null
        else -> trimmedTo(bounds.intersect(cut))
    }
}

/** This rounded rectangle on [kept], within it: square at the corners of the edges [kept] moved in. */
private fun RoundRect.trimmedTo(kept: Rect): RoundRect {
    val top = kept.top > top
    val bottom = kept.bottom < bottom
    val left = kept.left > left
    val right = kept.right < right

    fun corner(
        trimmed: Boolean,
        radius: CornerRadius,
    ) = if (trimmed) CornerRadius.Zero else radius

    return RoundRect(
        rect = kept,
        topLeft = corner(top || left, topLeftCornerRadius),
        topRight = corner(top || right, topRightCornerRadius),
        bottomRight = corner(bottom || right, bottomRightCornerRadius),
        bottomLeft = corner(bottom || left, bottomLeftCornerRadius),
    )
}
