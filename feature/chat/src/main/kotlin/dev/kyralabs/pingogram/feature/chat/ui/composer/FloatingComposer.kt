package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.theme.composerBarColor
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.snapWhenReducedMotion
import kotlinx.coroutines.flow.collectLatest

// The composer floats over the messages (docs/DESIGN_SYSTEM.md §6): nothing behind it, with or without a wallpaper.

/**
 * The one floating bar that holds the composer: [composerBarColor] at the floating toolbar's elevation,
 * `sizes.composerBar` (64 dp) tall at one line with `extraLargeIncreased` corners, which ease to `extraLarge` on the
 * motion scheme's spatial spring once it is taller ([BarShape]). Every touch on it stays on it (a [Surface] lets none
 * through), so none reaches the messages behind.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // ContainerExpandedElevationWithFab
@Composable
internal fun ComposerBarSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = rememberBarShape()
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = MaterialTheme.sizes.composerBar)
                .onSizeChanged { shape.onHeight(it.height) },
        shape = shape,
        color = composerBarColor(),
        shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/**
 * What sits above the bar (suggestions, inline results, the reply or edit bar) on one card of the bar's color and
 * elevation with `extraLarge` corners, as far from the sides as the bar; nothing while none shows.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // ContainerExpandedElevationWithFab
@Composable
internal fun ComposerCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small),
        shape = MaterialTheme.shapes.extraLarge,
        color = composerBarColor(),
        shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        content = content,
    )
}

@Composable
internal fun rememberBarShape(): BarShape {
    val oneLineHeight = with(LocalDensity.current) { MaterialTheme.sizes.composerBar.toPx() }
    val oneLine = MaterialTheme.shapes.extraLargeIncreased
    val taller = MaterialTheme.shapes.extraLarge
    val shape = remember(oneLineHeight, oneLine, taller) { BarShape(oneLineHeight, oneLine, taller) }
    val spec by rememberUpdatedState(snapWhenReducedMotion(MaterialTheme.motionScheme.defaultSpatialSpec<Float>()))
    LaunchedEffect(shape) {
        snapshotFlow { shape.isTaller }.collectLatest { taller ->
            shape.progress?.animateTo(if (taller) 1f else 0f, spec)
        }
    }
    return shape
}

/**
 * The bar's shape: [oneLine] corners while it is as tall as one line of text ([oneLineHeight], pixels), easing to
 * [taller] ones as it grows. The progress is read when the outline is made, so it redraws and recomposes nothing; the
 * first height sets it at once, so a chat opens on its draft without a morph.
 */
@Stable
internal class BarShape(
    private val oneLineHeight: Float,
    private val oneLine: CornerBasedShape,
    private val taller: CornerBasedShape,
) : Shape {
    var isTaller by mutableStateOf(false)
        private set

    /** 0 at one line, 1 when taller; null until the bar is measured. */
    var progress by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
        private set

    fun onHeight(height: Int) {
        // A pixel more is rounding, not a line.
        isTaller = height > oneLineHeight + 1
        if (progress == null) progress = Animatable(if (isTaller) 1f else 0f)
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val start = oneLine.topStart.toPx(size, density)
        val end = taller.topStart.toPx(size, density)
        val radius = lerp(start, end, progress?.value ?: 0f).coerceIn(0f, size.minDimension / 2)
        return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radius)))
    }
}
