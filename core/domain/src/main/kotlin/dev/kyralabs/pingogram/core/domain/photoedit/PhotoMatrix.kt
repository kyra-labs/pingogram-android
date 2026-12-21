package dev.kyralabs.pingogram.core.domain.photoedit

/**
 * An affine 3 × 3 matrix whose last row is 0, 0, 1. [values] are in `android.graphics.Matrix.setValues` order, so
 * `core:data` and the screen apply the same numbers.
 */
class PhotoMatrix internal constructor(
    /** The first two rows: x' = v0·x + v1·y + v2, y' = v3·x + v4·y + v5. */
    private val v: FloatArray,
) {
    init {
        require(v.size == AFFINE) { "An affine matrix has six values" }
    }

    fun mapX(
        x: Float,
        y: Float,
    ): Float = v[SCALE_X] * x + v[SKEW_X] * y + v[TRANS_X]

    fun mapY(
        x: Float,
        y: Float,
    ): Float = v[SKEW_Y] * x + v[SCALE_Y] * y + v[TRANS_Y]

    /** The nine values, row by row. */
    fun values(): FloatArray = v.copyOf(SIZE).also { it[SIZE - 1] = 1f }

    /** [other] first, then this. */
    fun after(other: PhotoMatrix): PhotoMatrix {
        val o = other.v
        return PhotoMatrix(
            floatArrayOf(
                v[SCALE_X] * o[SCALE_X] + v[SKEW_X] * o[SKEW_Y],
                v[SCALE_X] * o[SKEW_X] + v[SKEW_X] * o[SCALE_Y],
                v[SCALE_X] * o[TRANS_X] + v[SKEW_X] * o[TRANS_Y] + v[TRANS_X],
                v[SKEW_Y] * o[SCALE_X] + v[SCALE_Y] * o[SKEW_Y],
                v[SKEW_Y] * o[SKEW_X] + v[SCALE_Y] * o[SCALE_Y],
                v[SKEW_Y] * o[TRANS_X] + v[SCALE_Y] * o[TRANS_Y] + v[TRANS_Y],
            ),
        )
    }

    /** The matrix that undoes this one, as the screen needs to turn a touch into the source's coordinates. */
    fun inverted(): PhotoMatrix {
        val det = v[SCALE_X] * v[SCALE_Y] - v[SKEW_X] * v[SKEW_Y]
        require(det != 0f) { "A matrix that flattens the picture cannot be inverted" }
        val a = v[SCALE_Y] / det
        val b = -v[SKEW_X] / det
        val d = -v[SKEW_Y] / det
        val e = v[SCALE_X] / det
        return PhotoMatrix(
            floatArrayOf(
                a,
                b,
                -(a * v[TRANS_X] + b * v[TRANS_Y]),
                d,
                e,
                -(
                    d * v[TRANS_X] +
                        e * v[TRANS_Y]
                ),
            ),
        )
    }

    override fun equals(other: Any?): Boolean = other is PhotoMatrix && v.contentEquals(other.v)

    override fun hashCode(): Int = v.contentHashCode()

    override fun toString(): String = "PhotoMatrix(${v.joinToString()})"

    companion object {
        private const val SCALE_X = 0
        private const val SKEW_X = 1
        private const val TRANS_X = 2
        private const val SKEW_Y = 3
        private const val SCALE_Y = 4
        private const val TRANS_Y = 5
        private const val AFFINE = 6
        private const val SIZE = 9

        val IDENTITY = scale(1f, 1f)

        fun scale(
            x: Float,
            y: Float,
        ) = PhotoMatrix(floatArrayOf(x, 0f, 0f, 0f, y, 0f))

        fun translate(
            x: Float,
            y: Float,
        ) = PhotoMatrix(floatArrayOf(1f, 0f, x, 0f, 1f, y))
    }
}
