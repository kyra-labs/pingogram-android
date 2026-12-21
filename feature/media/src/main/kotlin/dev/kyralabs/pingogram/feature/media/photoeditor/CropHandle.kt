package dev.kyralabs.pingogram.feature.media.photoeditor

/**
 * A handle of the crop frame and the sides it moves. Left and right are the photo's, which right to left does not
 * mirror; with a fixed ratio only the corners resize ([isCorner]).
 */
internal enum class CropHandle(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false,
) {
    TopLeft(left = true, top = true),
    Top(top = true),
    TopRight(top = true, right = true),
    Right(right = true),
    BottomRight(right = true, bottom = true),
    Bottom(bottom = true),
    BottomLeft(left = true, bottom = true),
    Left(left = true),
    ;

    val isCorner: Boolean get() = (left || right) && (top || bottom)
}
