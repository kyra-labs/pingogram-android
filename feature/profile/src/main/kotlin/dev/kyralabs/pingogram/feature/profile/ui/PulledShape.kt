package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.lerp

/**
 * The corners of a header's picture as far as [pull] has it: [percent] of its own size at rest, so a circle stays round
 * while it grows, and as wide as the page square at the top and [wide]'s at the bottom.
 */
internal fun pulledShape(
    percent: Int,
    wide: CornerBasedShape,
    pull: HeaderPicturePull?,
): CornerBasedShape {
    val rest = CornerSize(percent)
    return if (pull == null) {
        RoundedCornerShape(rest)
    } else {
        RoundedCornerShape(
            topStart = PulledCorner(rest, ZeroCornerSize, pull),
            topEnd = PulledCorner(rest, ZeroCornerSize, pull),
            bottomEnd = PulledCorner(rest, wide.bottomEnd, pull),
            bottomStart = PulledCorner(rest, wide.bottomStart, pull),
        )
    }
}

private class PulledCorner(
    private val rest: CornerSize,
    private val wide: CornerSize,
    private val pull: HeaderPicturePull,
) : CornerSize {
    override fun toPx(
        shapeSize: Size,
        density: Density,
    ) = lerp(rest.toPx(shapeSize, density), wide.toPx(shapeSize, density), pull.progress.coerceIn(0f, 1f))
}
