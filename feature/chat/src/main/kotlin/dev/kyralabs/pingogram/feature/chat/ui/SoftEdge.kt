package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * How content that goes on past an edge fades out there: over [height], growing with how much more there is. A mask,
 * for content with no single color behind it (`composer/EdgeFades.kt` paints over one); [opaque] is any opaque color.
 */
@Immutable
internal data class SoftEdge(
    val height: Dp,
    val opaque: Color,
)

/** Where the message menu goes on, and a long message above it. */
@Composable
internal fun menuSoftEdge() = SoftEdge(MaterialTheme.spacing.extraLarge, MenuDefaults.groupStandardContainerColor)

/**
 * Fades out what is drawn in [layer] at its top, with [above] more pixels past it, and its bottom, with [below], over
 * [grown] of the [edge]'s height.
 */
internal fun DrawScope.soften(
    edge: SoftEdge,
    layer: Rect,
    above: Float,
    below: Float,
    grown: Float = 1f,
) {
    val height = edge.height.toPx()
    val reach = height * grown.coerceIn(0f, 1f)
    if (reach <= 0f) return
    val top = edge.opaque.copy(alpha = (above / height).coerceIn(0f, 1f))
    val bottom = edge.opaque.copy(alpha = (below / height).coerceIn(0f, 1f))
    mask(layer, top, from = layer.top, to = layer.top + reach)
    mask(layer, bottom, from = layer.bottom, to = layer.bottom - reach)
}

/** Takes away what is drawn in [layer] by [color]'s alpha at the height [from], by nothing at [to]. */
private fun DrawScope.mask(
    layer: Rect,
    color: Color,
    from: Float,
    to: Float,
) {
    val top = minOf(from, to)
    drawRect(
        brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), startY = from, endY = to),
        topLeft = Offset(layer.left, top),
        size = layer.size.copy(height = maxOf(from, to) - top),
        blendMode = BlendMode.DstOut,
    )
}
