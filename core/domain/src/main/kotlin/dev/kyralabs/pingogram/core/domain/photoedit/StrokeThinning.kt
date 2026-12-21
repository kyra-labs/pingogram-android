package dev.kyralabs.pingogram.core.domain.photoedit

import kotlin.math.hypot

/**
 * Drops the points of a finished stroke that add nothing visible (Ramer–Douglas–Peucker), so a page of scribbles
 * stays a few tens of kilobytes. Distances are measured after scaling x by `scaleX` and y by `scaleY`: the points are
 * fractions of the photo, the tolerance is in the screen's pixels.
 */
object StrokeThinning {
    fun thin(
        points: FloatArray,
        tolerance: Float,
        scaleX: Float = 1f,
        scaleY: Float = 1f,
    ): FloatArray {
        val count = points.size / 2
        if (count <= 2) return points.copyOf()
        val scaled = Scaled(points, scaleX, scaleY)
        val keep = BooleanArray(count)
        keep[0] = true
        keep[count - 1] = true
        // Segments still to look at, as pairs of point indices: no recursion, however long the stroke.
        val pending = ArrayDeque(listOf(0, count - 1))
        while (pending.isNotEmpty()) {
            val first = pending.removeFirst()
            val last = pending.removeFirst()
            var farthest = -1
            var farthestDistance = tolerance
            for (i in first + 1 until last) {
                val d = scaled.distanceToSegment(i, first, last)
                if (d > farthestDistance) {
                    farthest = i
                    farthestDistance = d
                }
            }
            if (farthest >= 0) {
                keep[farthest] = true
                pending.addAll(listOf(first, farthest, farthest, last))
            }
        }
        val out = FloatArray(keep.count { it } * 2)
        var o = 0
        for (i in 0 until count) {
            if (keep[i]) {
                out[o++] = points[2 * i]
                out[o++] = points[2 * i + 1]
            }
        }
        return out
    }

    /** The points as the picture shows them: fractions scaled to its pixels. */
    private class Scaled(
        private val points: FloatArray,
        private val scaleX: Float,
        private val scaleY: Float,
    ) {
        fun x(i: Int) = points[2 * i] * scaleX

        fun y(i: Int) = points[2 * i + 1] * scaleY

        /** How far point [i] lies from the segment between points [a] and [b]. */
        fun distanceToSegment(
            i: Int,
            a: Int,
            b: Int,
        ): Float {
            val dx = x(b) - x(a)
            val dy = y(b) - y(a)
            val lengthSquared = dx * dx + dy * dy
            val along = if (lengthSquared == 0f) 0f else ((x(i) - x(a)) * dx + (y(i) - y(a)) * dy) / lengthSquared
            val t = along.coerceIn(0f, 1f)
            return hypot(x(i) - (x(a) + t * dx), y(i) - (y(a) + t * dy))
        }
    }
}
