package dev.kyralabs.pingogram.core.domain.photoedit

/**
 * The part of the upright source a [PhotoEdit] keeps, as fractions (0 to 1) of its width and height, so one edit fits
 * the compressed copy and the original alike.
 */
data class CropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    init {
        require(left >= 0f && left < right && right <= 1f) { "The crop's left and right must be 0 ≤ left < right ≤ 1" }
        require(top >= 0f && top < bottom && bottom <= 1f) { "The crop's top and bottom must be 0 ≤ top < bottom ≤ 1" }
    }

    val width: Float get() = right - left
    val height: Float get() = bottom - top

    companion object {
        /** The whole picture. */
        val FULL = CropRect(0f, 0f, 1f, 1f)
    }
}
