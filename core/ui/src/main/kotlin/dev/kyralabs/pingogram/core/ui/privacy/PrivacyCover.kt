package dev.kyralabs.pingogram.core.ui.privacy

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import dev.kyralabs.pingogram.core.ui.theme.sizes
import kotlin.math.max

/**
 * How the privacy screen covers text (`REQUIREMENTS.md` FR-X25): blurred by [radius] (API 31+), else filled with
 * [color], cut to [shape], or to [lineShape] where the cover is as low as one line of text, which [shape] would make
 * a pill.
 */
@Immutable
class PrivacyCover(
    val radius: Dp,
    val color: Color,
    val shape: Shape,
    val lineShape: Shape = shape,
) {
    /** The shape for a cover of [size]: [lineShape] where [shape]'s corners would take most of its height. */
    fun shapeFor(
        size: Size,
        density: Density,
    ): Shape {
        val corner = (shape as? CornerBasedShape)?.topStart?.toPx(size, density) ?: return shape
        return if (corner * PILL_HEIGHTS > size.height) lineShape else shape
    }

    private companion object {
        /** A cover lower than this many corner radii reads as a pill. */
        const val PILL_HEIGHTS = 4
    }
}

/**
 * The theme's [PrivacyCover] for text as large as [largest], the largest style under it ([privacyBlurRadius]), cut to
 * [shape], the covered thing's own; without one, to the theme's small shape, as text gets, and to its extra small
 * shape where the text is one line.
 */
@Composable
fun privacyCoverFor(
    largest: TextStyle,
    shape: Shape? = null,
): PrivacyCover =
    PrivacyCover(
        radius =
            privacyBlurRadius(
                base = MaterialTheme.sizes.privacyScreenBlur,
                text = largest.fontSize,
                reference = MaterialTheme.typography.bodyLarge.fontSize,
                density = LocalDensity.current,
            ),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = shape ?: MaterialTheme.shapes.small,
        lineShape = shape ?: MaterialTheme.shapes.extraSmall,
    )

/**
 * The blur that makes [text] unreadable: [base] for `bodyLarge` at its default size ([reference], at font scale 1),
 * growing in proportion with the size [text] is drawn at, after the system's font scale and the app's text size;
 * never less than [base].
 */
fun privacyBlurRadius(
    base: Dp,
    text: TextUnit,
    reference: TextUnit,
    density: Density,
): Dp {
    if (!text.isSp || !reference.isSp) return base
    val drawn = with(density) { text.toDp() }
    return base * max(1f, drawn.value / reference.value)
}

/**
 * Draws what it is set on under [cover], as much as [amount] says (0 none, 1 all; read in the draw phase, so a fade
 * recomposes nothing): blurred on API 31+ (a `RenderEffect`), filled below, both cut to the cover's shape, so no
 * straight edge shows inside a round bubble. The whole fill draws nothing of what is under it.
 */
fun Modifier.privacyCovered(
    cover: PrivacyCover,
    amount: () -> Float = Whole,
): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        graphicsLayer {
            val blur = cover.radius.toPx() * amount()
            if (blur > 0f) {
                renderEffect = BlurEffect(blur, blur, TileMode.Decal)
                shape = cover.shapeFor(size, this)
                clip = true
            }
        }
    } else {
        drawWithContent {
            val covered = amount()
            if (covered < 1f) drawContent()
            if (covered > 0f) {
                val outline = cover.shapeFor(size, this).createOutline(size, layoutDirection, this)
                drawOutline(outline, cover.color, alpha = covered)
            }
        }
    }

private val Whole: () -> Float = { 1f }
