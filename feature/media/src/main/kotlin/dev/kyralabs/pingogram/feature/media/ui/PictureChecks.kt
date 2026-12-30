package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * Where [picture] has transparent parts, light checks behind them (`docs/DESIGN_SYSTEM.md` §13, Media viewer): what
 * this draws, the picture and the sharp squares over it, is one layer with the checks under it, which fades in with
 * [alpha]. So an opaque part never shows them, not even while it fades in, and a sharp square can replace what is below
 * it ([RegionLayer]). The checks move with the picture and keep their size on the screen at any [zoom]. A picture
 * without an alpha channel is drawn as it is, with no layer.
 */
@Composable
internal fun Modifier.onChecks(
    picture: PictureAlpha,
    alpha: () -> Float,
    zoom: () -> Float,
): Modifier {
    val side = MaterialTheme.spacing.medium
    val light = MaterialTheme.pingogramColors.checkLight
    val dark = MaterialTheme.pingogramColors.checkDark
    return drawWithCache {
        // Read as it draws, not as it composes: the first frame with the picture has its checks.
        if (picture.hasAlpha) {
            val checks = checks(side.roundToPx(), light, dark)
            val layer = Paint()
            onDrawWithContent {
                layer.alpha = alpha()
                drawContext.canvas.saveLayer(size.toRect(), layer)
                drawContent()
                drawChecks(checks, zoom())
                drawContext.canvas.restore()
            }
        } else {
            onDrawWithContent { drawContent() }
        }
    }
}

/** [checks] under what was drawn, in a box that shows [zoom] times as large around its middle. */
private fun DrawScope.drawChecks(
    checks: Brush,
    zoom: Float,
) {
    scale(1f / zoom) {
        drawRect(checks, center * (1f - zoom), size * zoom, blendMode = BlendMode.DstOver)
    }
}

/** Checks of [side] pixels in [light] and [dark], repeated in both directions. */
private fun checks(
    side: Int,
    light: Color,
    dark: Color,
): Brush {
    val edge = side.toFloat()
    val tile = ImageBitmap(side * 2, side * 2, hasAlpha = false)
    val paint = Paint()
    with(Canvas(tile)) {
        paint.color = light
        drawRect(Rect(0f, 0f, edge * 2, edge * 2), paint)
        paint.color = dark
        drawRect(Rect(edge, 0f, edge * 2, edge), paint)
        drawRect(Rect(0f, edge, edge, edge * 2), paint)
    }
    return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}
