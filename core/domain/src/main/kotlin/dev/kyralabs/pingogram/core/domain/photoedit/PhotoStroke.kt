package dev.kyralabs.pingogram.core.domain.photoedit

/**
 * One line drawn on a photo. [points] holds x, y pairs as fractions of the upright source's width and height, so the
 * line stays on what it was drawn over when the crop changes afterwards; it is never changed after construction.
 * [width] is a fraction of the edited picture's shorter side; [color] is ARGB, fixed when drawn.
 */
class PhotoStroke(
    val tool: StrokeTool,
    val color: Int,
    val width: Float,
    val points: FloatArray,
) {
    init {
        require(points.isNotEmpty() && points.size % 2 == 0) { "A stroke needs whole x, y pairs" }
        require(width > 0f) { "A stroke needs a width" }
    }

    val pointCount: Int get() = points.size / 2

    /** This stroke's width in pixels on an [output] of the edit. */
    fun widthOn(output: PixelSize): Float = width * minOf(output.width, output.height)

    override fun equals(other: Any?): Boolean =
        other is PhotoStroke &&
            tool == other.tool &&
            color == other.color &&
            width == other.width &&
            points.contentEquals(other.points)

    override fun hashCode(): Int =
        ((tool.hashCode() * HASH + color) * HASH + width.hashCode()) * HASH +
            points.contentHashCode()

    override fun toString() = "PhotoStroke(tool=$tool, width=$width, points=$pointCount)"

    private companion object {
        const val HASH = 31
    }
}
