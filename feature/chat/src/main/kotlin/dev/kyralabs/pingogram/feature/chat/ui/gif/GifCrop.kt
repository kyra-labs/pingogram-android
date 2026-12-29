package dev.kyralabs.pingogram.feature.chat.ui.gif

import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.unit.IntSize

/**
 * The size a video is shown at: its coded [width] × [height] with pixels [sarWidth] : [sarHeight] wide, turned by
 * [rotation] degrees (a quarter turn swaps the sides). Null without a coded size; square pixels without a ratio.
 */
internal fun videoDisplaySize(
    width: Int,
    height: Int,
    rotation: Int = 0,
    sarWidth: Int = 0,
    sarHeight: Int = 0,
): IntSize? {
    if (width <= 0 || height <= 0) return null
    val hasRatio = sarWidth > 0 && sarHeight > 0
    val wide = if (hasRatio) (width.toLong() * sarWidth / sarHeight).toInt().coerceAtLeast(1) else width
    val isTurned = (rotation % HALF_TURN + HALF_TURN) % HALF_TURN == QUARTER_TURN
    return if (isTurned) IntSize(height, wide) else IntSize(wide, height)
}

/**
 * The transform of a surface of [box] pixels that plays a video shown at [video]: a surface stretches the video over
 * all of itself, so this scales it about its middle until it covers the box at its own shape, cropped at the sides or
 * at top and bottom like the still under it. Null where less than a pixel would be cropped, or a size is unknown.
 */
internal fun gifCropTransform(
    video: IntSize?,
    box: IntSize,
): Matrix? {
    if (video == null || minOf(video.width, video.height, box.width, box.height) <= 0) return null
    // How much wider the video is than the box, as a ratio of their shapes.
    val wider = video.width.toDouble() * box.height / (video.height.toDouble() * box.width)
    val scaleX = if (wider > 1) wider.toFloat() else 1f
    val scaleY = if (wider < 1) (1 / wider).toFloat() else 1f
    val overflow = maxOf(box.width * (scaleX - 1), box.height * (scaleY - 1))
    return Matrix().takeIf { overflow >= 1f }?.apply {
        values[Matrix.ScaleX] = scaleX
        values[Matrix.ScaleY] = scaleY
        values[Matrix.TranslateX] = box.width * (1 - scaleX) / 2
        values[Matrix.TranslateY] = box.height * (1 - scaleY) / 2
    }
}

private const val QUARTER_TURN = 90
private const val HALF_TURN = 180
