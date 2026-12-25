package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.component.MAX_CORNER_PARTS
import dev.kyralabs.pingogram.core.ui.component.clipCorners
import dev.kyralabs.pingogram.core.ui.component.cornerPartOutline
import dev.kyralabs.pingogram.core.ui.component.cornerPartRadii

/**
 * Where a container transform clips its morphing corners. The renderer clips to a rectangle, or to a rounded rectangle
 * whose corners share one radius, directly; a rounded rectangle whose corners differ, as a grouped bubble's media has
 * them, it draws through a mask it makes and uploads in every frame.
 */
internal enum class TransformCorners {
    /** One rounded rectangle over the bounds, in the overlay ([MorphingClip]): screens and buttons. */
    Overlay,

    /**
     * The content's own clip, scaled with it to the bounds: a bubble's media, clipped as in the bubble
     * ([clipCorners]). The overlay only clips to the bounds within the conversation's viewport ([ViewportClip]).
     */
    Content,

    /**
     * Layers inside the bounds, each clipped to a round rect of one radius ([morphingCorners]): the viewer's media.
     * The overlay only clips to the bounds within the conversation's viewport ([ViewportClip]).
     */
    Layers,
}

/**
 * The shared bounds of a media's transform, cut to the conversation's viewport as the media nears its bubble
 * ([viewportClip]) with [viewport]: a rectangle ([overlayClipRect]). The media's corners are clipped inside the bounds
 * ([TransformCorners]).
 */
internal class ViewportClip(
    private val viewport: ViewportClipping?,
    private val fraction: () -> Float,
) : SharedTransitionScope.OverlayClip {
    private val path = Path()

    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        val cut = viewport?.let { viewportClip(it.viewports.current, bounds, it.atBubble(fraction())) }
        // A rectangle: the renderer clips to it directly, without a mask.
        path.rewind()
        overlayClipRect(cut, bounds)?.let(path::addRect)
        return path
    }
}

/** [bounds] within [cut] ([viewportClip]): all of them where there is none, nothing where they do not meet. */
internal fun overlayClipRect(
    cut: Rect?,
    bounds: Rect,
): Rect? =
    when {
        cut == null -> bounds
        cut.overlaps(bounds) -> bounds.intersect(cut)
        else -> null
    }

/**
 * The overlay's clip of a container transform whose corners are clipped as this says, at [fraction] of its way, around
 * content that keeps its [resting] size where it does.
 */
internal fun TransformCorners.overlayClip(
    counterpart: () -> CornerBasedShape,
    shape: CornerBasedShape,
    viewport: ViewportClipping?,
    resting: RestingSize?,
    fraction: () -> Float,
): SharedTransitionScope.OverlayClip =
    if (this == TransformCorners.Overlay) {
        MorphingClip(counterpart, shape, resting, fraction)
    } else {
        ViewportClip(viewport, fraction)
    }

/**
 * This shared content with its corners morphing from [counterpart]'s to [shape]'s inside the bounds, where [corners]
 * says so ([TransformCorners.Layers]); as it is otherwise.
 */
internal fun Modifier.cornersInside(
    corners: TransformCorners,
    counterpart: () -> CornerBasedShape,
    shape: CornerBasedShape,
    fraction: () -> Float,
): Modifier = if (corners == TransformCorners.Layers) morphingCorners(counterpart, shape, fraction) else this

/**
 * Clips to corners that go from those of [from] to those of [to] as [fraction] goes from 0 to 1 ([CornerMorph]), all
 * read in the draw phase, as [clipCorners] clips a bubble's media: in up to [MAX_CORNER_PARTS] layers, each clipped
 * to a round rect of one radius ([CornerMorph.layer]). Once every corner is under half a pixel the layers no longer
 * clip.
 */
internal fun Modifier.morphingCorners(
    from: () -> CornerBasedShape,
    to: CornerBasedShape,
    fraction: () -> Float,
): Modifier =
    (0 until MAX_CORNER_PARTS).fold(this) { clipped, part ->
        clipped.graphicsLayer {
            val layer = CornerMorph(from(), to).layer(fraction(), part, size, this)
            clip = layer != null
            shape = layer ?: RectangleShape
        }
    }

/** Corners that go from those of [from] to those of [to] as a fraction goes from 0 to 1. */
@Immutable
internal data class CornerMorph(
    val from: CornerBasedShape,
    val to: CornerBasedShape,
) {
    /**
     * [rect] with the corners at [fraction], each by its size on [rect], in pixels, mirrored in right-to-left
     * layouts.
     */
    fun at(
        fraction: Float,
        rect: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): RoundRect {
        val size = rect.size

        fun radius(
            start: CornerSize,
            end: CornerSize,
        ) = CornerRadius(lerp(start.toPx(size, density), end.toPx(size, density), fraction).coerceAtLeast(0f))

        val topStart = radius(from.topStart, to.topStart)
        val topEnd = radius(from.topEnd, to.topEnd)
        val bottomEnd = radius(from.bottomEnd, to.bottomEnd)
        val bottomStart = radius(from.bottomStart, to.bottomStart)
        val ltr = layoutDirection == LayoutDirection.Ltr
        return RoundRect(
            rect = rect,
            topLeft = if (ltr) topStart else topEnd,
            topRight = if (ltr) topEnd else topStart,
            bottomRight = if (ltr) bottomEnd else bottomStart,
            bottomLeft = if (ltr) bottomStart else bottomEnd,
        )
    }

    /**
     * What layer [part] of [morphingCorners] clips to over a box of [size] at [fraction]: a round rect of one radius;
     * null where it does not clip, as the corners need fewer layers or are all under half a pixel.
     */
    fun layer(
        fraction: Float,
        part: Int,
        size: Size,
        density: Density,
    ): Shape? {
        val t = fraction.coerceIn(0f, 1f)
        // How many layers the corners take, and their radii, are the same in either layout direction.
        val radii = cornerPartRadii(at(t, size.toRect(), LayoutDirection.Ltr, density))
        val clips = part < radii.size && radii.max() >= HALF_PIXEL
        return if (clips) MorphedCornerPart(this, t, part) else null
    }
}

/** Layer [part] of [morphingCorners] for [morph] at [fraction]. */
@Immutable
private data class MorphedCornerPart(
    val morph: CornerMorph,
    val fraction: Float,
    val part: Int,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = cornerPartOutline(morph.at(fraction, size.toRect(), layoutDirection, density), part, size)
}

/** Corners under this many pixels are as good as square: the layers of [morphingCorners] stop clipping. */
private const val HALF_PIXEL = 0.5f
