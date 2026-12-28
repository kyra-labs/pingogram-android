package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import dev.kyralabs.pingogram.core.ui.theme.sizes

/**
 * The picture of one of [PictureChoices], as large as [modifier] says: what [draw] draws, cut off at a rounded frame
 * that is `primary` as far as [chosen] says, which is read as it draws. Decorative, so screen readers skip it.
 */
@Composable
internal fun ChoicePicture(
    chosen: () -> Float,
    modifier: Modifier = Modifier,
    draw: DrawScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val frame = if (colors.surface.luminance() < HALF) colors.outline else colors.outlineVariant
    val shape = MaterialTheme.shapes.largeIncreased
    val frameWidth = MaterialTheme.sizes.selectedCardOutline
    Spacer(
        modifier.clip(shape).drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            // Its outer half is outside the clip.
            val stroke = Stroke(frameWidth.toPx() * 2)
            onDrawBehind {
                draw()
                drawOutline(outline, lerp(frame, colors.primary, chosen()), style = stroke)
            }
        },
    )
}

private const val HALF = 0.5f
