package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.theme.sizes

// What a [WideChoicePicture] is drawn with. Places and sizes are fractions of the picture's width, from its start edge,
// so a drawing grows with its picture and is mirrored in right-to-left layouts.

/** A [ChoicePicture] as wide as its choice, up to a limit, and as tall as [aspectRatio] says. */
@Composable
internal fun WideChoicePicture(
    aspectRatio: Float,
    chosen: () -> Float,
    draw: DrawScope.() -> Unit,
) {
    val width = Modifier.widthIn(max = MaterialTheme.sizes.choicePicture).fillMaxWidth()
    ChoicePicture(chosen, width.aspectRatio(aspectRatio), draw)
}

/** A bubble, a sheet or, where nothing else is said, a line of text. */
internal fun DrawScope.drawBlock(
    color: Color,
    start: Float,
    top: Float,
    width: Float,
    height: Float = LINE,
    corner: Float = height / 2,
) = drawRoundRect(
    color = color,
    topLeft = Offset(leftOf(start, width), size.width * top),
    size = Size(size.width * width, size.width * height),
    cornerRadius = CornerRadius(size.width * corner),
)

/** An avatar or a button. */
internal fun DrawScope.drawDisc(
    color: Color,
    start: Float,
    top: Float,
    diameter: Float,
) = drawBlock(color, start, top, diameter, diameter)

/** The left edge, in pixels, of what is [width] wide and begins [start] from the start edge. */
internal fun DrawScope.leftOf(
    start: Float,
    width: Float,
): Float = size.width * if (layoutDirection == LayoutDirection.Rtl) 1f - start - width else start

/** How tall a line of text is. */
private const val LINE = 0.05f
